// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScoreCalibratorTest {

    private static final int SIZE = 1_000;
    private static final double QUANTILE = 0.999;
    private static final double EXACT = 1e-12;

    @Test
    void reportsFullExactlyOnceAndIgnoresLaterScores() {
        ScoreCalibrator calibrator = new ScoreCalibrator(2, QUANTILE);

        assertFalse(calibrator.add(0.1));
        assertTrue(calibrator.add(0.2));
        assertFalse(calibrator.add(0.9));
        assertEquals(0.2, calibrator.threshold(), EXACT);
    }

    @Test
    void thresholdIsTheNearestRankQuantile() {
        ScoreCalibrator calibrator = new ScoreCalibrator(SIZE, QUANTILE);
        // Scores 1..1000 in reverse order; the 99.9th percentile by nearest rank is the 999th.
        for (int i = SIZE; i >= 1; i--) {
            calibrator.add(i / (double) SIZE);
        }

        assertEquals(0.999, calibrator.threshold(), EXACT);
    }

    @Test
    void thresholdBeforeCalibrationCompletesIsAnError() {
        ScoreCalibrator calibrator = new ScoreCalibrator(SIZE, QUANTILE);
        calibrator.add(0.5);

        assertThrows(IllegalStateException.class, calibrator::threshold);
    }
}
