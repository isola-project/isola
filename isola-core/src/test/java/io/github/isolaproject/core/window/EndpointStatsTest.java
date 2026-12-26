// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class EndpointStatsTest {

    private static final long SEED = 7L;
    private static final int SAMPLES = 20_000;
    private static final double RELATIVE_TOLERANCE = 0.05;
    private static final double EXACT = 1e-12;
    private static final long CONSTANT_SIZE = 512L;
    private static final double LOG_MEAN = 6.0;
    private static final double LOG_SPREAD = 0.8;
    private static final int UNIFORM_MAX = 1_000;

    @Test
    void emptyStatsHaveNoMedian() {
        EndpointStats stats = new EndpointStats();

        assertEquals(0L, stats.count());
        assertTrue(Double.isNaN(stats.medianRequestBytes()));
    }

    @Test
    void fewerThanFiveSizesGiveTheExactMedian() {
        EndpointStats stats = new EndpointStats();
        stats.recordRequestBytes(300L);
        stats.recordRequestBytes(100L);
        stats.recordRequestBytes(200L);
        assertEquals(200.0, stats.medianRequestBytes(), EXACT);

        stats.recordRequestBytes(400L);
        assertEquals(250.0, stats.medianRequestBytes(), EXACT);
    }

    @Test
    void constantSizesGiveThatSize() {
        EndpointStats stats = new EndpointStats();
        for (int i = 0; i < SAMPLES; i++) {
            stats.recordRequestBytes(CONSTANT_SIZE);
        }

        assertEquals(CONSTANT_SIZE, stats.medianRequestBytes(), EXACT);
        assertEquals(SAMPLES, stats.count());
    }

    @Test
    void uniformSizesAreCloseToTheTrueMedian() {
        Random random = new Random(SEED);
        long[] sizes = new long[SAMPLES];
        for (int i = 0; i < SAMPLES; i++) {
            sizes[i] = random.nextInt(UNIFORM_MAX + 1);
        }
        assertCloseToTrueMedian(sizes);
    }

    @Test
    void skewedSizesAreCloseToTheTrueMedian() {
        Random random = new Random(SEED);
        long[] sizes = new long[SAMPLES];
        for (int i = 0; i < SAMPLES; i++) {
            sizes[i] = Math.round(Math.exp(LOG_MEAN + LOG_SPREAD * random.nextGaussian()));
        }
        assertCloseToTrueMedian(sizes);
    }

    @Test
    void rejectsNegativeSizes() {
        assertThrows(IllegalArgumentException.class, () -> new EndpointStats().recordRequestBytes(-1L));
    }

    private static void assertCloseToTrueMedian(long[] sizes) {
        EndpointStats stats = new EndpointStats();
        for (long size : sizes) {
            stats.recordRequestBytes(size);
        }
        long[] sorted = sizes.clone();
        Arrays.sort(sorted);
        double trueMedian = sorted[sorted.length / 2];
        double estimate = stats.medianRequestBytes();

        assertTrue(Math.abs(estimate - trueMedian) <= RELATIVE_TOLERANCE * trueMedian,
                "estimate " + estimate + ", true median " + trueMedian);
    }
}
