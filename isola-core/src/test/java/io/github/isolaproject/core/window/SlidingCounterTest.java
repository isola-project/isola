// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SlidingCounterTest {

    /** Aligned to a bucket boundary, so bucket edges fall on whole multiples of {@link #BUCKET}. */
    private static final Instant START = Instant.parse("2026-12-06T10:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int BUCKETS = 6;
    private static final Duration BUCKET = WINDOW.dividedBy(BUCKETS);
    private static final Duration JUST_UNDER = Duration.ofMillis(1);

    @Test
    void emptyCounterSumsToZero() {
        assertEquals(0L, new SlidingCounter(WINDOW, BUCKETS).sum(START));
    }

    @Test
    void sumsAmountsInsideTheWindow() {
        SlidingCounter counter = new SlidingCounter(WINDOW, BUCKETS);
        counter.add(START, 1L);
        counter.add(START.plus(BUCKET), 2L);
        counter.add(START.plus(BUCKET).plusSeconds(1), 3L);

        assertEquals(6L, counter.sum(START.plus(BUCKET.multipliedBy(2))));
    }

    @Test
    void amountsLeaveTheWindowAWholeBucketAtATime() {
        SlidingCounter counter = new SlidingCounter(WINDOW, BUCKETS);
        counter.add(START, 1L);

        assertEquals(1L, counter.sum(START.plus(WINDOW).minus(JUST_UNDER)));
        assertEquals(0L, counter.sum(START.plus(WINDOW)));
    }

    @Test
    void reusedSlotStartsFromZero() {
        SlidingCounter counter = new SlidingCounter(WINDOW, BUCKETS);
        counter.add(START, 5L);
        counter.add(START.plus(WINDOW), 1L);

        assertEquals(1L, counter.sum(START.plus(WINDOW)));
    }

    @Test
    void lateArrivalInsideTheWindowCounts() {
        SlidingCounter counter = new SlidingCounter(WINDOW, BUCKETS);
        counter.add(START.plus(BUCKET.multipliedBy(2)), 1L);
        counter.add(START, 1L);

        assertEquals(2L, counter.sum(START.plus(BUCKET.multipliedBy(2))));
    }

    @Test
    void lateArrivalOlderThanTheWindowIsDropped() {
        SlidingCounter counter = new SlidingCounter(WINDOW, BUCKETS);
        counter.add(START.plus(WINDOW), 1L);
        counter.add(START, 1L);

        assertEquals(1L, counter.sum(START.plus(WINDOW)));
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new SlidingCounter(WINDOW, 0));
        assertThrows(IllegalArgumentException.class, () -> new SlidingCounter(Duration.ZERO, BUCKETS));
        assertThrows(IllegalArgumentException.class, () -> new SlidingCounter(Duration.ofMillis(1_001), BUCKETS));
        assertThrows(IllegalArgumentException.class, () -> new SlidingCounter(WINDOW, BUCKETS).add(START, -1L));
    }
}
