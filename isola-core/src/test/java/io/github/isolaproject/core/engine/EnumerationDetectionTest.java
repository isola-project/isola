// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.Contribution;
import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import io.github.isolaproject.core.feature.DistinctObjectIdsExtractor;
import io.github.isolaproject.core.feature.InterArrivalExtractor;
import io.github.isolaproject.core.feature.RequestRateExtractor;
import io.github.isolaproject.core.feature.SequentialIdExtractor;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * End to end: normal users read their own accounts with bursty, human timing while the engine
 * learns and calibrates; then an attacker walks account IDs at a steady pace. A small, seeded
 * simulation, not the benchmark: it checks that the pieces work together.
 */
class EnumerationDetectionTest {

    private static final long SEED = 11L;
    private static final Instant START = Instant.parse("2026-12-06T08:00:00Z");
    private static final String ACCOUNTS = "GET /accounts/{id}";
    private static final int USERS = 60;
    private static final int ACCOUNTS_PER_USER = 2;
    private static final Duration SIMULATION = Duration.ofMinutes(40);
    private static final Duration ATTACK_START = Duration.ofMinutes(25);
    private static final Duration ATTACK_LENGTH = Duration.ofMinutes(5);
    private static final long ATTACK_INTERVAL_MILLIS = 400L;
    private static final int FIRST_PROBED_ID = 50_000;
    private static final double MISSING_SHARE = 0.7;
    private static final int ATTACK_WARM_UP = 30;
    private static final double MIN_DETECTION_RATE = 0.9;
    private static final double MAX_FALSE_POSITIVE_RATE = 0.01;

    /** Mean pause between a user's bursts, and the chance a request follows quickly in a burst. */
    private static final double MEAN_PAUSE_SECONDS = 25.0;
    private static final double BURST_CHANCE = 0.35;
    private static final double MAX_BURST_GAP_SECONDS = 3.0;
    private static final double MIN_GAP_SECONDS = 0.2;

    private static final EngineConfig CONFIG = EngineConfig.defaults()
            .withLearningGates(Duration.ofMinutes(10), 2_000)
            .withCalibrationScores(2_000);

    private static final Set<String> ENUMERATION_SIGNALS = Set.of(
            DistinctObjectIdsExtractor.DISTINCT_OBJECT_IDS_10M,
            SequentialIdExtractor.SEQUENTIAL_ID_RATIO_10M,
            InterArrivalExtractor.INTER_ARRIVAL_CV_1M,
            RequestRateExtractor.REQUESTS_1M,
            RequestRateExtractor.REQUESTS_10M);

    private static final List<Outcome> NORMAL_AFTER_CALIBRATION = new ArrayList<>();
    private static final List<Outcome> ATTACK = new ArrayList<>();
    private static GroupStatus finalStatus;

    @BeforeAll
    static void simulate() {
        DefaultIsolaEngine engine = DefaultIsolaEngine.builder()
                .config(CONFIG)
                .trainingExecutor(Runnable::run)
                .build();
        Random random = new Random(SEED);
        List<Request> requests = new ArrayList<>();
        for (int user = 0; user < USERS; user++) {
            addNormalUser(requests, random, user);
        }
        addAttacker(requests, random);
        requests.sort(Comparator.comparing(Request::at));

        for (Request request : requests) {
            boolean calibrated = engine.status().stream().anyMatch(GroupStatus::calibrated);
            ThreatAssessment assessment = engine.assess(request.incoming());
            engine.observe(request.incoming().completed(request.status(), request.responseBytes(), Duration.ofMillis(8)));
            if (request.attack()) {
                ATTACK.add(new Outcome(assessment, calibrated));
            } else if (calibrated) {
                NORMAL_AFTER_CALIBRATION.add(new Outcome(assessment, true));
            }
        }
        finalStatus = engine.status().getFirst();
    }

    @Test
    void engineIsCalibratedInShadowModeBeforeTheAttack() {
        assertEquals(Mode.SHADOW, finalStatus.mode());
        assertTrue(ATTACK.stream().allMatch(Outcome::calibrated), "calibration finished before the attack");
    }

    @Test
    void enumerationIsFlaggedOnceItHasAHistory() {
        List<Outcome> afterWarmUp = ATTACK.subList(ATTACK_WARM_UP, ATTACK.size());
        long flagged = afterWarmUp.stream().filter(Outcome::flagged).count();
        double rate = flagged / (double) afterWarmUp.size();

        assertTrue(rate >= MIN_DETECTION_RATE, "detection rate " + rate);
    }

    @Test
    void flagsExplainTheEnumerationInFeatureTerms() {
        Outcome last = ATTACK.getLast();
        List<Contribution> reasons = last.assessment().topReasons();

        assertTrue(last.flagged());
        assertEquals(DefaultIsolaEngine.TOP_REASONS, reasons.size());
        assertTrue(reasons.stream().anyMatch(r -> ENUMERATION_SIGNALS.contains(r.feature())), reasons.toString());
        String reason = ((Verdict.Flag) last.assessment().verdict()).reason();
        assertTrue(reason.contains("baseline median"), reason);
    }

    @Test
    void normalUsersAreRarelyFlagged() {
        long flagged = NORMAL_AFTER_CALIBRATION.stream().filter(Outcome::flagged).count();
        double rate = flagged / (double) NORMAL_AFTER_CALIBRATION.size();

        assertTrue(NORMAL_AFTER_CALIBRATION.size() > 1_000, "normal requests " + NORMAL_AFTER_CALIBRATION.size());
        assertTrue(rate <= MAX_FALSE_POSITIVE_RATE, "false positive rate " + rate + " (" + flagged + ")");
    }

    private static void addNormalUser(List<Request> requests, Random random, int user) {
        String identity = "user-" + user;
        String clientIp = "10.1." + user / 250 + "." + user % 250;
        double seconds = random.nextDouble() * MEAN_PAUSE_SECONDS;
        while (seconds < SIMULATION.toSeconds()) {
            int account = 1_000 + user * 10 + random.nextInt(ACCOUNTS_PER_USER) * 5;
            Instant at = START.plusMillis(Math.round(seconds * 1_000));
            long requestBytes = 120 + random.nextInt(60);
            long responseBytes = 1_800 + random.nextInt(600);
            requests.add(new Request(RequestEvent.incoming(at, identity, clientIp, ACCOUNTS,
                    Integer.toString(account), requestBytes), 200, responseBytes, false));
            seconds += random.nextDouble() < BURST_CHANCE
                    ? MIN_GAP_SECONDS + random.nextDouble() * MAX_BURST_GAP_SECONDS
                    : -MEAN_PAUSE_SECONDS * Math.log(1.0 - random.nextDouble());
        }
    }

    private static void addAttacker(List<Request> requests, Random random) {
        long attacks = ATTACK_LENGTH.toMillis() / ATTACK_INTERVAL_MILLIS;
        for (int i = 0; i < attacks; i++) {
            Instant at = START.plus(ATTACK_START).plusMillis(i * ATTACK_INTERVAL_MILLIS);
            boolean missing = random.nextDouble() < MISSING_SHARE;
            requests.add(new Request(RequestEvent.incoming(at, "attacker", "198.51.100.66", ACCOUNTS,
                    Integer.toString(FIRST_PROBED_ID + i), 150), missing ? 404 : 200, missing ? 90 : 2_000, true));
        }
    }

    private record Request(RequestEvent incoming, int status, long responseBytes, boolean attack) {

        Instant at() {
            return incoming.timestamp();
        }
    }

    private record Outcome(ThreatAssessment assessment, boolean calibrated) {

        boolean flagged() {
            return assessment.verdict() instanceof Verdict.Flag;
        }
    }
}
