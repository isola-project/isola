// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.LoginAttempt;
import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import io.github.isolaproject.core.feature.RequestRateExtractor;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;

class DefaultIsolaEngineTest {

    private static final Instant START = Instant.parse("2026-12-06T10:00:00Z");
    private static final String ACCOUNTS = "GET /accounts/{id}";
    private static final String LOGIN = "POST /login";
    private static final String STUFFING_IP = "203.0.113.9";
    private static final Duration LEARNING_DURATION = Duration.ofMinutes(10);
    private static final int LEARNING_SAMPLES = 300;
    private static final int CALIBRATION_SCORES = 100;
    private static final int USERS = 20;
    private static final Duration STEP = Duration.ofSeconds(1);
    private static final long REQUEST_BYTES = 150L;
    private static final long RESPONSE_BYTES = 2_000L;
    private static final Duration LATENCY = Duration.ofMillis(5);
    private static final int OK = 200;
    private static final int UNAUTHORIZED = 401;
    private static final Executor SAME_THREAD = Runnable::run;

    private static final EngineConfig CONFIG = EngineConfig.defaults()
            .withLearningGates(LEARNING_DURATION, LEARNING_SAMPLES)
            .withCalibrationScores(CALIBRATION_SCORES);

    @Test
    void newEndpointGroupLearnsAndAllows() {
        DefaultIsolaEngine engine = engine(CONFIG);

        ThreatAssessment assessment = engine.assess(incoming(START, "user-1", ACCOUNTS, "1001"));

        assertEquals(Mode.LEARNING, assessment.mode());
        assertInstanceOf(Verdict.Allow.class, assessment.verdict());
        assertEquals(0.0, assessment.score());
        assertTrue(assessment.topReasons().isEmpty());
    }

    @Test
    void manySamplesAreNotEnoughBeforeTheMinimumDuration() {
        DefaultIsolaEngine engine = engine(CONFIG);
        Instant end = normalTraffic(engine, START, Duration.ofMillis(100), LEARNING_SAMPLES * 2);

        assertTrue(end.isBefore(START.plus(LEARNING_DURATION)));
        assertEquals(Mode.LEARNING, statusOf(engine, ACCOUNTS).mode());
    }

    @Test
    void theMinimumDurationIsNotEnoughWithoutSamples() {
        DefaultIsolaEngine engine = engine(CONFIG);
        normalTraffic(engine, START, Duration.ofMinutes(1), LEARNING_SAMPLES / 10);

        assertEquals(Mode.LEARNING, statusOf(engine, ACCOUNTS).mode());
    }

    @Test
    void entersShadowWhenBothGatesPassThenCalibrates() {
        DefaultIsolaEngine engine = engine(CONFIG);
        Instant end = learnUntilShadow(engine);
        GroupStatus shadow = statusOf(engine, ACCOUNTS);

        assertEquals(Mode.SHADOW, shadow.mode());
        assertFalse(shadow.calibrated());
        assertTrue(shadow.samples() >= LEARNING_SAMPLES);

        normalTraffic(engine, end, STEP, CALIBRATION_SCORES);
        GroupStatus calibrated = statusOf(engine, ACCOUNTS);

        assertTrue(calibrated.calibrated());
        assertTrue(calibrated.flagThreshold() > 0.0 && calibrated.flagThreshold() <= 1.0);
    }

    @Test
    void shadowAssessmentsCarryAScoreAndNeverThrottleOrBlock() {
        DefaultIsolaEngine engine = engine(CONFIG);
        Instant end = learnUntilShadow(engine);

        ThreatAssessment assessment = engine.assess(incoming(end, "user-1", ACCOUNTS, "1001"));

        assertEquals(Mode.SHADOW, assessment.mode());
        assertTrue(assessment.score() > 0.0);
        assertFalse(assessment.verdict() instanceof Verdict.Throttle || assessment.verdict() instanceof Verdict.Block);
    }

    @Test
    void guardRuleFlagsWhileStillLearningAndKeepsTheSampleClean() {
        DefaultIsolaEngine engine = engine(CONFIG);
        Instant at = START;
        for (int i = 0; i < GuardRule.DEFAULT_FAILED_LOGINS_PER_IDENTITY; i++) {
            at = at.plus(STEP);
            failedLogin(engine, at, "victim");
        }
        long samplesBefore = statusOf(engine, LOGIN).samples();

        ThreatAssessment assessment = engine.assess(loginAttempt(at.plus(STEP), "victim"));

        assertEquals(Mode.LEARNING, assessment.mode());
        assertEquals(DefaultIsolaEngine.GUARD_SCORE, assessment.score());
        Verdict.Flag flag = assertInstanceOf(Verdict.Flag.class, assessment.verdict());
        assertTrue(flag.reason().startsWith("guard rule failed-logins-per-identity"), flag.reason());
        assertEquals(samplesBefore, statusOf(engine, LOGIN).samples(), "flagged requests are not training data");
    }

    @Test
    void deviationRuleFlagsValuesFarBeyondTheTrainingRange() {
        DefaultIsolaEngine engine = engine(CONFIG);
        Instant at = learnUntilShadow(engine);
        Duration humanPace = Duration.ofSeconds(10);

        // Normal users alternate between two object IDs; this caller walks through new ones.
        Verdict.Flag deviation = null;
        for (int i = 0; i < 10 && deviation == null; i++) {
            at = at.plus(humanPace);
            RequestEvent incoming = incoming(at, "walker", ACCOUNTS, Integer.toString(5_000 + i));
            ThreatAssessment assessment = engine.assess(incoming);
            engine.observe(completed(incoming, OK));
            if (assessment.verdict() instanceof Verdict.Flag flag && flag.reason().startsWith("deviation rule")) {
                assertEquals(DefaultIsolaEngine.GUARD_SCORE, assessment.score());
                deviation = flag;
            }
        }

        assertTrue(deviation != null, "walker flagged by the deviation rule");
        assertTrue(deviation.reason().startsWith("deviation rule: distinctObjectIds.10m = "), deviation.reason());
        assertTrue(deviation.reason().contains("training max 1"), deviation.reason());
    }

    @Test
    void flaggedCallerStaysOutOfTheTrainingSampleForASession() {
        DefaultIsolaEngine engine = engine(CONFIG);
        Instant at = START;
        for (int i = 0; i <= GuardRule.DEFAULT_FAILED_LOGINS_PER_IDENTITY; i++) {
            at = at.plus(STEP);
            failedLogin(engine, at, "victim");
        }
        // Past the 10-minute feature windows, so no rule fires, but within the session.
        Instant later = at.plus(Duration.ofMinutes(15));
        assertInstanceOf(Verdict.Allow.class, engine.assess(fromStuffingIp(later)).verdict());
        assertEquals(0, statusOf(engine, ACCOUNTS).samples(), "flagged session is not training data");

        engine.assess(fromStuffingIp(at.plus(CONFIG.identityTtl())));
        assertEquals(1, statusOf(engine, ACCOUNTS).samples());
    }

    @Test
    void retrainsAfterTheIntervalAndKeepsTheThreshold() {
        Duration interval = Duration.ofMinutes(30);
        DefaultIsolaEngine engine = engine(CONFIG.withRetrainInterval(interval));
        Instant end = learnUntilShadow(engine);
        end = normalTraffic(engine, end, STEP, CALIBRATION_SCORES);
        GroupStatus first = statusOf(engine, ACCOUNTS);

        // Same pace as during learning: a pace change would be flagged and starve the training sample.
        normalTraffic(engine, end, STEP, (int) interval.toSeconds() + 1);
        GroupStatus retrained = statusOf(engine, ACCOUNTS);

        assertNotEquals(first.modelTrainedAt(), retrained.modelTrainedAt(),
                "unflagged requests since calibration: " + (retrained.samples() - first.samples()));
        assertTrue(retrained.calibrated(), "a retrained model keeps flagging with the previous threshold");
    }

    @Test
    void failsOpenWhenAnExtractorThrows() {
        DefaultIsolaEngine engine = DefaultIsolaEngine.builder()
                .config(CONFIG.withGuardRules(List.of()))
                .extractors(List.of(new FailingExtractor()))
                .trainingExecutor(SAME_THREAD)
                .build();
        RequestEvent incoming = incoming(START, "user-1", ACCOUNTS, null);

        ThreatAssessment assessment = engine.assess(incoming);

        assertInstanceOf(Verdict.Allow.class, assessment.verdict());
        assertEquals(Mode.LEARNING, assessment.mode());
        assertDoesNotThrow(() -> engine.observe(completed(incoming, OK)));
    }

    @Test
    void failsOpenWhenAnExtractorReturnsTheWrongNumberOfValues() {
        FeatureExtractor wrongLength = new FailingExtractor() {
            @Override
            public double[] extract(RequestEvent incoming, FeatureContext context) {
                return new double[] {1.0, 2.0};
            }
        };
        DefaultIsolaEngine engine = DefaultIsolaEngine.builder()
                .config(CONFIG.withGuardRules(List.of()))
                .extractors(List.of(wrongLength))
                .trainingExecutor(SAME_THREAD)
                .build();

        assertInstanceOf(Verdict.Allow.class, engine.assess(incoming(START, "user-1", ACCOUNTS, null)).verdict());
    }

    @Test
    void rejectedTrainingRunLeavesTheGroupLearning() {
        Executor rejecting = task -> {
            throw new RejectedExecutionException("full");
        };
        DefaultIsolaEngine engine = DefaultIsolaEngine.builder().config(CONFIG).trainingExecutor(rejecting).build();

        assertDoesNotThrow(() -> learnUntil(engine, START.plus(LEARNING_DURATION).plus(LEARNING_DURATION)));
        assertEquals(Mode.LEARNING, statusOf(engine, ACCOUNTS).mode());
    }

    @Test
    void endpointGroupsBeyondTheLimitShareOneGroup() {
        DefaultIsolaEngine engine = engine(CONFIG.withLimits(EngineConfig.DEFAULT_MAX_IDENTITIES, 2));
        engine.assess(incoming(START, "user-1", "GET /a", null));
        engine.assess(incoming(START, "user-1", "GET /b", null));
        engine.assess(incoming(START, "user-1", "GET /c", null));
        engine.assess(incoming(START, "user-1", "GET /d", null));

        List<String> names = engine.status().stream().map(GroupStatus::endpointGroup).toList();
        assertEquals(List.of(DefaultIsolaEngine.OVERFLOW_GROUP, "GET /a", "GET /b"), names);
    }

    @Test
    void identitiesBeyondTheLimitShareOneWindow() {
        DefaultIsolaEngine engine = engine(CONFIG.withLimits(2, EngineConfig.DEFAULT_MAX_ENDPOINT_GROUPS));
        for (int i = 0; i < USERS; i++) {
            engine.observe(completed(incoming(START, "user-" + i, ACCOUNTS, null), OK));
        }

        assertEquals(2, engine.trackedWindows());
    }

    @Test
    void idleIdentitiesAreForgotten() {
        DefaultIsolaEngine engine = engine(CONFIG);
        for (int i = 0; i < USERS; i++) {
            engine.observe(completed(incoming(START, "user-" + i, ACCOUNTS, null), OK));
        }
        Instant afterTtl = START.plus(EngineConfig.DEFAULT_IDENTITY_TTL).plus(DefaultIsolaEngine.SWEEP_INTERVAL);
        engine.observe(completed(incoming(afterTtl, "late-user", ACCOUNTS, null), OK));

        // The late user's identity window and client-IP window.
        assertEquals(2, engine.trackedWindows());
    }

    @Test
    void ipOnlyCallersUseOneWindow() {
        DefaultIsolaEngine engine = engine(CONFIG);
        RequestEvent ipOnly = RequestEvent.incoming(START, "198.51.100.1", "198.51.100.1", ACCOUNTS, null, REQUEST_BYTES);
        engine.observe(completed(ipOnly, OK));

        assertEquals(1, engine.trackedWindows());
    }

    @Test
    void guardRuleOnAnUnknownFeatureIsRejected() {
        EngineConfig config = CONFIG.withGuardRules(List.of(new GuardRule("r", "no.such.feature", 1)));

        assertThrows(IllegalArgumentException.class, () -> DefaultIsolaEngine.builder().config(config).build());
        assertThrows(IllegalArgumentException.class, () -> DefaultIsolaEngine.builder().identityKey(new byte[1]));
    }

    @Test
    void assessmentCanBeBoundForTheHandler() throws Exception {
        DefaultIsolaEngine engine = engine(CONFIG);
        ThreatAssessment assessment = engine.assess(incoming(START, "user-1", ACCOUNTS, null));

        ThreatAssessment seen = ScopedValue.where(IsolaEngine.CURRENT, assessment).call(IsolaEngine.CURRENT::get);

        assertSame(assessment, seen);
        assertFalse(IsolaEngine.CURRENT.isBound());
    }

    @Test
    void statusIsNullFreeWhileLearningExceptForTheModelTime() {
        DefaultIsolaEngine engine = engine(CONFIG);
        engine.assess(incoming(START, "user-1", ACCOUNTS, null));
        GroupStatus status = statusOf(engine, ACCOUNTS);

        assertEquals(START, status.learningSince());
        assertNull(status.modelTrainedAt());
        assertFalse(status.calibrated());
    }

    private static DefaultIsolaEngine engine(EngineConfig config) {
        return DefaultIsolaEngine.builder().config(config).trainingExecutor(SAME_THREAD).build();
    }

    /** Sends normal traffic until the group leaves learning; returns the time of the last request. */
    private static Instant learnUntilShadow(DefaultIsolaEngine engine) {
        Instant at = START;
        do {
            at = normalTraffic(engine, at, STEP, USERS);
        } while (statusOf(engine, ACCOUNTS).mode() == Mode.LEARNING);
        return at;
    }

    private static void learnUntil(DefaultIsolaEngine engine, Instant end) {
        Instant at = START;
        while (at.isBefore(end)) {
            at = normalTraffic(engine, at, STEP, USERS);
        }
    }

    /** Users take turns reading their own two accounts; returns the time of the last request. */
    private static Instant normalTraffic(DefaultIsolaEngine engine, Instant from, Duration step, int requests) {
        Instant at = from;
        for (int i = 0; i < requests; i++) {
            at = at.plus(step);
            int user = i % USERS;
            String objectId = Integer.toString(1_000 + user * 10 + (i / USERS) % 2 * 5);
            RequestEvent incoming = incoming(at, "user-" + user, ACCOUNTS, objectId);
            engine.assess(incoming);
            engine.observe(completed(incoming, OK));
        }
        return at;
    }

    private static void failedLogin(DefaultIsolaEngine engine, Instant at, String username) {
        RequestEvent incoming = loginAttempt(at, username);
        engine.assess(incoming);
        RequestEvent done = completed(incoming, UNAUTHORIZED);
        engine.observe(done.withLogin(done.login().withOutcome(LoginAttempt.Outcome.FAILED)));
    }

    private static RequestEvent loginAttempt(Instant at, String username) {
        return RequestEvent.incoming(at, STUFFING_IP, STUFFING_IP, LOGIN, null, REQUEST_BYTES)
                .withLogin(LoginAttempt.pending(username));
    }

    /** An ordinary request from the IP-only caller that sends the failed logins. */
    private static RequestEvent fromStuffingIp(Instant at) {
        return RequestEvent.incoming(at, STUFFING_IP, STUFFING_IP, ACCOUNTS, "1001", REQUEST_BYTES);
    }

    private static RequestEvent incoming(Instant at, String identity, String group, String objectId) {
        return RequestEvent.incoming(at, identity, "10.0.0." + Math.floorMod(identity.hashCode(), 250),
                group, objectId, REQUEST_BYTES);
    }

    private static RequestEvent completed(RequestEvent incoming, int status) {
        return incoming.completed(status, RESPONSE_BYTES, LATENCY);
    }

    private static GroupStatus statusOf(DefaultIsolaEngine engine, String group) {
        return engine.status().stream()
                .filter(status -> status.endpointGroup().equals(group))
                .findFirst()
                .orElseThrow();
    }

    /** Throws from every call, to exercise fail-open. */
    private static class FailingExtractor implements FeatureExtractor {

        @Override
        public List<String> featureNames() {
            return List.of(RequestRateExtractor.REQUESTS_1M);
        }

        @Override
        public double[] extract(RequestEvent incoming, FeatureContext context) {
            throw new IllegalStateException("extract failed");
        }

        @Override
        public void observe(RequestEvent completed, FeatureContext context) {
            throw new IllegalStateException("observe failed");
        }
    }
}
