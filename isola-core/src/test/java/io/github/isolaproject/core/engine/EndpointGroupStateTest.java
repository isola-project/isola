// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class EndpointGroupStateTest {

    private static final Instant START = Instant.parse("2026-12-06T10:00:00Z");
    private static final Instant RETRAINED = START.plus(Duration.ofDays(1));
    private static final int CALIBRATION_SCORES = 100;
    private static final EngineConfig CONFIG = EngineConfig.defaults().withCalibrationScores(CALIBRATION_SCORES);
    private static final double TYPICAL = 0.50;
    private static final double FIRST_THRESHOLD = 0.60;
    private static final double ATTACK = 0.75;
    private static final double EXACT = 1e-12;

    /** With quantile 0.999 and factor 10, up to 1% of scores may exceed the carried threshold. */
    private static final int ALLOWED_ABOVE = (int) Math.round(
            EndpointGroupState.DRIFT_FACTOR * (1.0 - CONFIG.flagQuantile()) * CALIBRATION_SCORES);

    @Test
    void firstModelTakesItsCalibratedThreshold() {
        EndpointGroupState group = calibratedGroup();

        assertEquals(FIRST_THRESHOLD, group.model().threshold(), EXACT);
    }

    @Test
    void retrainedModelKeepsTheThresholdWhenAttacksAreInTheCalibrationWindow() {
        EndpointGroupState group = calibratedGroup();
        group.publish(null, null, RETRAINED, CALIBRATION_SCORES);

        calibrate(group, TYPICAL, ATTACK, ALLOWED_ABOVE);

        assertEquals(FIRST_THRESHOLD, group.model().threshold(), EXACT,
                "attack scores in the window must not raise the threshold to their level");
        assertEquals(RETRAINED, group.model().trainedAt());
    }

    @Test
    void retrainedModelRecalibratesWhenScoresDrift() {
        EndpointGroupState group = calibratedGroup();
        group.publish(null, null, RETRAINED, CALIBRATION_SCORES);

        calibrate(group, TYPICAL, ATTACK, ALLOWED_ABOVE + 1);

        assertEquals(ATTACK, group.model().threshold(), EXACT);
    }

    @Test
    void retrainedModelFlagsWithTheCarriedThresholdWhileCalibrating() {
        EndpointGroupState group = calibratedGroup();
        group.publish(null, null, RETRAINED, CALIBRATION_SCORES);

        assertTrue(group.model().flags(Math.nextUp(FIRST_THRESHOLD)));
    }

    private static EndpointGroupState calibratedGroup() {
        EndpointGroupState group = new EndpointGroupState("GET /accounts/{id}", CONFIG, START);
        group.publish(null, null, START, CALIBRATION_SCORES);
        calibrate(group, TYPICAL, FIRST_THRESHOLD, 1);
        return group;
    }

    /** Feeds a full calibration window: {@code high} scores of {@code highScore}, the rest {@code typical}. */
    private static void calibrate(EndpointGroupState group, double typical, double highScore, int high) {
        for (int i = 0; i < CALIBRATION_SCORES; i++) {
            group.recordShadowScore(i < high ? highScore : typical);
        }
    }
}
