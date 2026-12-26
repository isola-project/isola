// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ArrivalTimesTest {

    private static final Instant START = Instant.parse("2026-12-06T10:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int CAPACITY = 8;
    private static final double TOLERANCE = 1e-12;

    @Test
    void tooFewArrivalsGiveNoValue() {
        ArrivalTimes arrivals = new ArrivalTimes(CAPACITY);
        arrivals.record(START);
        arrivals.record(START.plusSeconds(1));

        assertFalse(arrivals.gapVariation(START.plusSeconds(1), WINDOW).isPresent());
    }

    @Test
    void evenlySpacedArrivalsHaveZeroVariation() {
        ArrivalTimes arrivals = new ArrivalTimes(CAPACITY);
        for (int i = 0; i < CAPACITY; i++) {
            arrivals.record(START.plusSeconds(i));
        }

        assertEquals(0.0, arrivals.gapVariation(START.plusSeconds(CAPACITY), WINDOW).orElseThrow(), TOLERANCE);
    }

    @Test
    void unevenGapsGiveTheirCoefficientOfVariation() {
        ArrivalTimes arrivals = new ArrivalTimes(CAPACITY);
        // Gaps of 1 s and 3 s: mean 2, standard deviation 1.
        arrivals.record(START);
        arrivals.record(START.plusSeconds(1));
        arrivals.record(START.plusSeconds(4));

        assertEquals(0.5, arrivals.gapVariation(START.plusSeconds(4), WINDOW).orElseThrow(), TOLERANCE);
    }

    @Test
    void outOfOrderArrivalsAreSorted() {
        ArrivalTimes arrivals = new ArrivalTimes(CAPACITY);
        arrivals.record(START.plusSeconds(4));
        arrivals.record(START);
        arrivals.record(START.plusSeconds(1));

        assertEquals(0.5, arrivals.gapVariation(START.plusSeconds(4), WINDOW).orElseThrow(), TOLERANCE);
    }

    @Test
    void arrivalsOutsideTheWindowAreIgnored() {
        ArrivalTimes arrivals = new ArrivalTimes(CAPACITY);
        arrivals.record(START);
        arrivals.record(START.plusSeconds(1));
        arrivals.record(START.plusSeconds(2));
        Instant muchLater = START.plus(WINDOW).plusSeconds(10);

        assertFalse(arrivals.gapVariation(muchLater, WINDOW).isPresent());
    }

    @Test
    void oldestArrivalsAreOverwrittenWhenFull() {
        ArrivalTimes arrivals = new ArrivalTimes(3);
        // An irregular early gap, then three evenly spaced arrivals that replace it.
        arrivals.record(START);
        arrivals.record(START.plusSeconds(10));
        arrivals.record(START.plusSeconds(11));
        arrivals.record(START.plusSeconds(12));

        assertEquals(0.0, arrivals.gapVariation(START.plusSeconds(12), WINDOW).orElseThrow(), TOLERANCE);
    }

    @Test
    void rejectsTooSmallCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new ArrivalTimes(ArrivalTimes.MIN_GAPS));
    }
}
