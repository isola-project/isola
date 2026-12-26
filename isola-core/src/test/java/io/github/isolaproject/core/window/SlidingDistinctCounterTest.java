// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SlidingDistinctCounterTest {

    /** Aligned to a sub-window boundary. */
    private static final Instant START = Instant.parse("2026-12-06T10:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(10);
    private static final int SUB_WINDOWS = 5;
    private static final Duration SUB_WINDOW = WINDOW.dividedBy(SUB_WINDOWS);
    private static final int PRECISION = 10;
    private static final Duration JUST_UNDER = Duration.ofMillis(1);
    private static final int EARLY_ITEMS = 20;
    private static final int LATE_ITEMS = 30;

    @Test
    void emptyCounterEstimatesZero() {
        assertEquals(0L, newCounter().estimate(START));
    }

    @Test
    void itemSeenInSeveralSubWindowsCountsOnce() {
        SlidingDistinctCounter counter = newCounter();
        for (int i = 0; i < SUB_WINDOWS; i++) {
            counter.add(START.plus(SUB_WINDOW.multipliedBy(i)), "1001");
        }

        assertEquals(1L, counter.estimate(START.plus(WINDOW).minus(JUST_UNDER)));
    }

    @Test
    void itemsAgeOutOneSubWindowAtATime() {
        SlidingDistinctCounter counter = newCounter();
        Instant later = START.plus(SUB_WINDOW.multipliedBy(2));
        addItems(counter, START, 0, EARLY_ITEMS);
        addItems(counter, later, EARLY_ITEMS, LATE_ITEMS);

        // Compare with plain sketches of the same items, so only the windowing is under test.
        assertEquals(unwindowedEstimate(0, EARLY_ITEMS + LATE_ITEMS),
                counter.estimate(START.plus(WINDOW).minus(JUST_UNDER)));
        assertEquals(unwindowedEstimate(EARLY_ITEMS, LATE_ITEMS), counter.estimate(START.plus(WINDOW)));
        assertEquals(0L, counter.estimate(later.plus(WINDOW)));
    }

    @Test
    void reusedSubWindowStartsEmpty() {
        SlidingDistinctCounter counter = newCounter();
        addItems(counter, START, 0, EARLY_ITEMS);
        counter.add(START.plus(WINDOW), "late");

        assertEquals(1L, counter.estimate(START.plus(WINDOW)));
    }

    @Test
    void lateArrivalOlderThanTheWindowIsDropped() {
        SlidingDistinctCounter counter = newCounter();
        counter.add(START.plus(WINDOW), "current");
        counter.add(START, "stale");

        assertEquals(1L, counter.estimate(START.plus(WINDOW)));
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> new SlidingDistinctCounter(WINDOW, SUB_WINDOWS, HyperLogLog.MAX_PRECISION + 1));
        assertThrows(IllegalArgumentException.class, () -> new SlidingDistinctCounter(WINDOW, 0, PRECISION));
    }

    private static SlidingDistinctCounter newCounter() {
        return new SlidingDistinctCounter(WINDOW, SUB_WINDOWS, PRECISION);
    }

    private static long unwindowedEstimate(int from, int count) {
        HyperLogLog sketch = new HyperLogLog(PRECISION);
        for (int i = from; i < from + count; i++) {
            sketch.add(Integer.toString(i));
        }
        return sketch.estimate();
    }

    private static void addItems(SlidingDistinctCounter counter, Instant at, int from, int count) {
        for (int i = from; i < from + count; i++) {
            counter.add(at, Integer.toString(i));
        }
    }
}
