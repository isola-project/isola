// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TrainingReservoirTest {

    private static final long SEED = 3L;
    private static final int CAPACITY = 500;
    private static final int STREAM = 100_000;
    private static final double HALF = 0.5;
    private static final double BALANCE_TOLERANCE = 0.08;

    @Test
    void keepsEverythingUntilFull() {
        TrainingReservoir reservoir = new TrainingReservoir(CAPACITY, SEED);
        for (int i = 0; i < CAPACITY; i++) {
            reservoir.add(new double[] {i});
        }

        assertEquals(CAPACITY, reservoir.size());
        assertEquals(CAPACITY, reservoir.seen());
    }

    @Test
    void sampleSpansTheWholeStream() {
        TrainingReservoir reservoir = new TrainingReservoir(CAPACITY, SEED);
        for (int i = 0; i < STREAM; i++) {
            reservoir.add(new double[] {i});
        }
        List<double[]> sample = reservoir.snapshot();
        long fromFirstHalf = sample.stream().filter(v -> v[0] < STREAM / 2.0).count();

        assertEquals(CAPACITY, sample.size());
        assertEquals(STREAM, reservoir.seen());
        assertTrue(Math.abs(fromFirstHalf / (double) CAPACITY - HALF) < BALANCE_TOLERANCE,
                "share from first half " + fromFirstHalf / (double) CAPACITY);
    }

    @Test
    void resetStartsANewPeriod() {
        TrainingReservoir reservoir = new TrainingReservoir(CAPACITY, SEED);
        reservoir.add(new double[] {1});
        reservoir.reset();

        assertEquals(0, reservoir.size());
        assertEquals(0, reservoir.seen());
        assertTrue(reservoir.snapshot().isEmpty());
    }
}
