// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class IdentityWindowTest {

    private static final Instant START = Instant.parse("2026-12-06T10:00:00Z");
    private static final CounterSpec REQUESTS_1M = new CounterSpec("requests.1m", Duration.ofMinutes(1), 60);
    private static final CounterSpec REQUESTS_10M = new CounterSpec("requests.10m", Duration.ofMinutes(10), 60);
    private static final DistinctSpec OBJECT_IDS = new DistinctSpec("objectIds.10m", Duration.ofMinutes(10), 5, 8);
    private static final String ACCOUNTS = "GET /accounts/{id}";
    private static final String ORDERS = "GET /orders/{id}";
    private static final Duration TTL = Duration.ofMinutes(15);
    private static final int THREADS = 16;
    private static final int ADDS_PER_THREAD = 10_000;

    @Test
    void unusedCountersAndSketchesReadZero() {
        IdentityWindow window = new IdentityWindow(START);

        assertEquals(0L, window.sum(REQUESTS_1M, START));
        assertEquals(0L, window.distinct(OBJECT_IDS, ACCOUNTS, START));
    }

    @Test
    void countersWithDifferentSpecsAreIndependent() {
        IdentityWindow window = new IdentityWindow(START);
        window.add(REQUESTS_1M, START, 1L);
        window.add(REQUESTS_10M, START, 1L);
        Instant fiveMinutesLater = START.plus(Duration.ofMinutes(5));

        assertEquals(0L, window.sum(REQUESTS_1M, fiveMinutesLater));
        assertEquals(1L, window.sum(REQUESTS_10M, fiveMinutesLater));
    }

    @Test
    void distinctCountsArePerScope() {
        IdentityWindow window = new IdentityWindow(START);
        window.addDistinct(OBJECT_IDS, ACCOUNTS, "1001", START);
        window.addDistinct(OBJECT_IDS, ACCOUNTS, "1002", START);
        window.addDistinct(OBJECT_IDS, ACCOUNTS, "1001", START);
        window.addDistinct(OBJECT_IDS, ORDERS, "1001", START);

        assertEquals(2L, window.distinct(OBJECT_IDS, ACCOUNTS, START));
        assertEquals(1L, window.distinct(OBJECT_IDS, ORDERS, START));
    }

    @Test
    void scopesBeyondTheLimitShareOneOverflowSketch() {
        IdentityWindow window = new IdentityWindow(START);
        for (int i = 0; i < IdentityWindow.MAX_SCOPES_PER_SPEC; i++) {
            window.addDistinct(OBJECT_IDS, "group-" + i, "1", START);
        }
        window.addDistinct(OBJECT_IDS, "extra-a", "x", START);
        window.addDistinct(OBJECT_IDS, "extra-b", "y", START);

        assertEquals(1L, window.distinct(OBJECT_IDS, "group-0", START));
        assertEquals(2L, window.distinct(OBJECT_IDS, "extra-a", START));
        assertEquals(2L, window.distinct(OBJECT_IDS, "never-seen", START));
    }

    @Test
    void flagsCountForTheGivenWindowAndKeepTheLatest() {
        IdentityWindow window = new IdentityWindow(START);
        Duration session = Duration.ofMinutes(30);
        assertFalse(window.flaggedWithin(START, session));

        window.markFlagged(START.plusSeconds(60));
        window.markFlagged(START);

        assertTrue(window.flaggedWithin(START.plusSeconds(60).plus(session).minusMillis(1), session));
        assertFalse(window.flaggedWithin(START.plusSeconds(60).plus(session), session));
    }

    @Test
    void lastSeenKeepsTheLatestInstantAndDrivesIdleness() {
        IdentityWindow window = new IdentityWindow(START);
        Instant latest = START.plus(Duration.ofMinutes(5));
        window.add(REQUESTS_1M, latest, 1L);
        window.add(REQUESTS_1M, START.plus(Duration.ofMinutes(1)), 1L);

        assertEquals(latest, window.lastSeen());
        assertFalse(window.isIdle(latest.plus(TTL).minusMillis(1), TTL));
        assertTrue(window.isIdle(latest.plus(TTL), TTL));
        assertThrows(IllegalArgumentException.class, () -> window.isIdle(latest, Duration.ZERO));
    }

    @Test
    void concurrentUpdatesAreNotLost() {
        IdentityWindow window = new IdentityWindow(START);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int t = 0; t < THREADS; t++) {
                executor.submit(() -> {
                    for (int i = 0; i < ADDS_PER_THREAD; i++) {
                        window.add(REQUESTS_10M, START, 1L);
                    }
                });
            }
        }

        assertEquals((long) THREADS * ADDS_PER_THREAD, window.sum(REQUESTS_10M, START));
    }

    @Test
    void scopedCountersReportOneSumPerScope() {
        IdentityWindow window = new IdentityWindow(START);
        window.addScoped(REQUESTS_10M, ACCOUNTS, START, 3L);
        window.addScoped(REQUESTS_10M, ORDERS, START, 1L);
        long[] sums = window.scopedSums(REQUESTS_10M, START);
        Arrays.sort(sums);

        assertArrayEquals(new long[] {1L, 3L}, sums);
        assertEquals(0L, window.sum(REQUESTS_10M, START), "scoped and unscoped counters are separate");
        assertEquals(0, window.scopedSums(REQUESTS_1M, START).length);
    }

    @Test
    void scopedCountersBeyondTheLimitShareOneOverflowSum() {
        IdentityWindow window = new IdentityWindow(START);
        for (int i = 0; i < IdentityWindow.MAX_SCOPES_PER_SPEC; i++) {
            window.addScoped(REQUESTS_10M, "group-" + i, START, 1L);
        }
        window.addScoped(REQUESTS_10M, "extra-a", START, 1L);
        window.addScoped(REQUESTS_10M, "extra-b", START, 1L);
        long[] sums = window.scopedSums(REQUESTS_10M, START);

        assertEquals(IdentityWindow.MAX_SCOPES_PER_SPEC + 1, sums.length);
        assertEquals(2L, Arrays.stream(sums).max().orElseThrow());
    }

    @Test
    void sequenceDetectsAdjacentIdsPerScope() {
        IdentityWindow window = new IdentityWindow(START);

        assertFalse(window.recordSequence(ACCOUNTS, 1001L, START), "first ID has no predecessor");
        assertTrue(window.recordSequence(ACCOUNTS, 1002L, START));
        assertTrue(window.recordSequence(ACCOUNTS, 1001L, START), "descending also counts");
        assertFalse(window.recordSequence(ACCOUNTS, 1001L, START), "a repeat is not a step");
        assertFalse(window.recordSequence(ACCOUNTS, 5000L, START));
        assertFalse(window.recordSequence(ORDERS, 5001L, START), "scopes are tracked separately");
    }

    @Test
    void arrivalVariationIsEmptyUntilEnoughArrivals() {
        IdentityWindow window = new IdentityWindow(START);
        Duration minute = Duration.ofMinutes(1);
        assertFalse(window.arrivalGapVariation(START, minute).isPresent());

        window.recordArrival(START);
        window.recordArrival(START.plusSeconds(1));
        window.recordArrival(START.plusSeconds(2));

        assertEquals(0.0, window.arrivalGapVariation(START.plusSeconds(2), minute).orElseThrow());
    }

    @Test
    void specsRejectInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new CounterSpec(" ", Duration.ofMinutes(1), 60));
        assertThrows(IllegalArgumentException.class, () -> new CounterSpec("c", Duration.ofMillis(1_001), 10));
        assertThrows(IllegalArgumentException.class, () -> new DistinctSpec("d", Duration.ofMinutes(10), 5, 3));
    }
}
