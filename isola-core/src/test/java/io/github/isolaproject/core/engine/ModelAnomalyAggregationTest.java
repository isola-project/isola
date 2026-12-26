// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Model anomalies flag a caller only once enough of them fall within the anomaly window. Uses a
 * one-feature extractor: learning sees values spread over 0..100, calibration only central values,
 * so the training maximum (100) scores clearly above the threshold while the deviation rule, which
 * needs twice the training maximum, stays silent.
 */
class ModelAnomalyAggregationTest {

    private static final Instant START = Instant.parse("2026-12-06T10:00:00Z");
    private static final String GROUP = "GET /items/{id}";
    private static final Duration STEP = Duration.ofSeconds(1);
    private static final int USERS = 20;
    private static final int RANGE = 101;
    private static final int SPREAD = 37;
    private static final int CENTRE = 45;
    private static final int CENTRE_WIDTH = 11;
    private static final int CALIBRATION_SCORES = 100;
    private static final int ANOMALY = 100;

    private static final EngineConfig CONFIG = EngineConfig.defaults()
            .withLearningGates(Duration.ofMinutes(10), 300)
            .withCalibrationScores(CALIBRATION_SCORES)
            .withGuardRules(List.of());

    @Test
    void singleAnomalyIsAllowedAndKeptOutOfTraining() {
        DefaultIsolaEngine engine = engine(CONFIG.withAnomaliesToFlag(2));
        Instant at = calibrated(engine);
        long samples = status(engine).samples();

        ThreatAssessment first = engine.assess(anomaly(at.plus(STEP)));

        assertInstanceOf(Verdict.Allow.class, first.verdict());
        assertTrue(first.score() > status(engine).flagThreshold(), "the model sees an anomaly");
        assertEquals(samples, status(engine).samples(), "anomalous requests are not training data");
    }

    @Test
    void enoughAnomaliesWithinTheWindowFlagTheCaller() {
        DefaultIsolaEngine engine = engine(CONFIG.withAnomaliesToFlag(2));
        Instant at = calibrated(engine);

        engine.assess(anomaly(at.plus(STEP)));
        ThreatAssessment second = engine.assess(anomaly(at.plus(STEP.multipliedBy(2))));

        Verdict.Flag flag = assertInstanceOf(Verdict.Flag.class, second.verdict());
        assertTrue(flag.reason().startsWith("anomaly score"), flag.reason());
    }

    @Test
    void anomaliesOutsideTheWindowDoNotAddUp() {
        DefaultIsolaEngine engine = engine(CONFIG.withAnomaliesToFlag(2));
        Instant at = calibrated(engine);

        engine.assess(anomaly(at.plus(STEP)));
        Instant later = at.plus(EngineConfig.ANOMALY_WINDOW).plus(Duration.ofMinutes(1));

        assertInstanceOf(Verdict.Allow.class, engine.assess(anomaly(later)).verdict());
    }

    @Test
    void oneAnomalyFlagsWhenConfiguredSo() {
        DefaultIsolaEngine engine = engine(CONFIG.withAnomaliesToFlag(1));
        Instant at = calibrated(engine);

        assertInstanceOf(Verdict.Flag.class, engine.assess(anomaly(at.plus(STEP))).verdict());
    }

    private static DefaultIsolaEngine engine(EngineConfig config) {
        return DefaultIsolaEngine.builder()
                .config(config)
                .extractors(List.of(new SizeExtractor()))
                .trainingExecutor(Runnable::run)
                .build();
    }

    /** Normal traffic until the group is in shadow mode with a calibrated threshold. */
    private static Instant calibrated(DefaultIsolaEngine engine) {
        Instant at = START;
        for (int i = 0; status(engine) == null || !status(engine).calibrated(); i++) {
            at = at.plus(STEP);
            boolean shadow = status(engine) != null && status(engine).mode() == Mode.SHADOW;
            int value = shadow ? CENTRE + i % CENTRE_WIDTH : i * SPREAD % RANGE;
            engine.assess(RequestEvent.incoming(at, "user-" + i % USERS, "10.0.0." + i % USERS, GROUP, null, value));
        }
        assertEquals(Mode.SHADOW, status(engine).mode());
        return at;
    }

    private static RequestEvent anomaly(Instant at) {
        return RequestEvent.incoming(at, "odd", "10.0.1.1", GROUP, null, ANOMALY);
    }

    private static GroupStatus status(DefaultIsolaEngine engine) {
        return engine.status().stream().filter(s -> s.endpointGroup().equals(GROUP)).findFirst().orElse(null);
    }

    /** One feature: the request size. */
    private static final class SizeExtractor implements FeatureExtractor {

        @Override
        public List<String> featureNames() {
            return List.of("size");
        }

        @Override
        public double[] extract(RequestEvent incoming, FeatureContext context) {
            return new double[] {incoming.requestBytes()};
        }

        @Override
        public void observe(RequestEvent completed, FeatureContext context) {
            // stateless
        }
    }
}
