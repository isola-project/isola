// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HyperLogLogTest {

    private static final int PRECISION = 12;
    private static final int SMALL_PRECISION = 8;
    private static final double STANDARD_ERROR_FACTOR = 1.04;
    private static final double SIGMAS = 3.0;
    private static final int SMALL_CARDINALITY = 200;
    private static final int LARGE_CARDINALITY = 100_000;
    private static final int TINY_CARDINALITY = 10;
    private static final int REPEATS = 5;

    @Test
    void emptySketchEstimatesZero() {
        assertEquals(0L, new HyperLogLog(PRECISION).estimate());
    }

    @Test
    void tinyCardinalitiesAreCountedWithinOne() {
        HyperLogLog sketch = new HyperLogLog(SMALL_PRECISION);
        for (int n = 1; n <= TINY_CARDINALITY; n++) {
            sketch.add(item(n));
            long estimate = sketch.estimate();
            assertTrue(Math.abs(estimate - n) <= 1, "n=" + n + ", estimate=" + estimate);
        }
    }

    @Test
    void smallCardinalityIsWithinThreeStandardErrors() {
        assertWithinThreeStandardErrors(SMALL_CARDINALITY);
    }

    @Test
    void largeCardinalityIsWithinThreeStandardErrors() {
        assertWithinThreeStandardErrors(LARGE_CARDINALITY);
    }

    @Test
    void duplicatesCountOnce() {
        HyperLogLog once = new HyperLogLog(PRECISION);
        HyperLogLog repeated = new HyperLogLog(PRECISION);
        for (int i = 0; i < SMALL_CARDINALITY; i++) {
            once.add(item(i));
            for (int r = 0; r < REPEATS; r++) {
                repeated.add(item(i));
            }
        }

        assertEquals(once.estimate(), repeated.estimate());
    }

    @Test
    void clearEmptiesTheSketch() {
        HyperLogLog sketch = new HyperLogLog(PRECISION);
        sketch.add(item(1));
        sketch.clear();

        assertEquals(0L, sketch.estimate());
    }

    @Test
    void rejectsPrecisionOutOfRange() {
        assertThrows(IllegalArgumentException.class, () -> new HyperLogLog(HyperLogLog.MIN_PRECISION - 1));
        assertThrows(IllegalArgumentException.class, () -> new HyperLogLog(HyperLogLog.MAX_PRECISION + 1));
    }

    private static void assertWithinThreeStandardErrors(int cardinality) {
        HyperLogLog sketch = new HyperLogLog(PRECISION);
        for (int i = 0; i < cardinality; i++) {
            sketch.add(item(i));
        }
        double relativeError = Math.abs(sketch.estimate() - cardinality) / (double) cardinality;
        double limit = SIGMAS * STANDARD_ERROR_FACTOR / Math.sqrt(1 << PRECISION);

        assertTrue(relativeError <= limit,
                "estimate " + sketch.estimate() + " for " + cardinality + ", relative error " + relativeError);
    }

    private static String item(int i) {
        return "account-" + i;
    }
}
