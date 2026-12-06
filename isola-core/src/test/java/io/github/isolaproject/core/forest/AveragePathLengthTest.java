// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AveragePathLengthTest {

    private static final double TOLERANCE = 1e-12;

    /** c(256) from the formula, as computed by scikit-learn's _average_path_length. */
    private static final double C_OF_256 = 10.244770920119917;

    @Test
    void zeroAndOnePointHaveNoPath() {
        assertEquals(0.0, AveragePathLength.of(0), TOLERANCE);
        assertEquals(0.0, AveragePathLength.of(1), TOLERANCE);
    }

    @Test
    void twoPointsHavePathLengthOne() {
        assertEquals(1.0, AveragePathLength.of(2), TOLERANCE);
    }

    @Test
    void matchesScikitLearnForTheDefaultSampleSize() {
        assertEquals(C_OF_256, AveragePathLength.of(IsolationForestConfig.DEFAULT_SAMPLE_SIZE), TOLERANCE);
    }

    @Test
    void growsWithTheNumberOfPoints() {
        double previous = AveragePathLength.of(2);
        for (int n = 3; n <= 1024; n++) {
            double current = AveragePathLength.of(n);
            assertTrue(current > previous, "c(n) must increase, failed at n=" + n);
            previous = current;
        }
    }
}
