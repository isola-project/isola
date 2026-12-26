// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.OptionalDouble;

/**
 * The most recent request arrival times, in a fixed ring buffer, for measuring how regular the
 * gaps between requests are. Scripted clients send at near-constant intervals (coefficient of
 * variation close to 0); people are bursty (around 1 or more).
 *
 * <p>Not thread-safe; see {@link IdentityWindow} for the synchronized container.
 */
public final class ArrivalTimes {

    /** At least this many gaps (so one more arrival) are needed for a coefficient of variation. */
    public static final int MIN_GAPS = 2;

    private static final int MIN_CAPACITY = MIN_GAPS + 1;

    private final long[] arrivalsMillis;
    private int size;
    private int next;

    /**
     * Creates an empty buffer.
     *
     * @param capacity number of most recent arrivals kept, at least {@value #MIN_CAPACITY}
     */
    public ArrivalTimes(int capacity) {
        if (capacity < MIN_CAPACITY) {
            throw new IllegalArgumentException("capacity must be at least " + MIN_CAPACITY + ": " + capacity);
        }
        arrivalsMillis = new long[capacity];
    }

    /**
     * Records an arrival; the oldest one is overwritten when the buffer is full.
     *
     * @param at when the request arrived
     */
    public void record(Instant at) {
        arrivalsMillis[next] = at.toEpochMilli();
        next = (next + 1) % arrivalsMillis.length;
        if (size < arrivalsMillis.length) {
            size++;
        }
    }

    /**
     * Coefficient of variation (standard deviation divided by mean) of the gaps between the
     * arrivals inside the window that ends at {@code now}. Arrivals recorded out of order are
     * sorted first.
     *
     * @param now    end of the window
     * @param window how far back to look
     * @return the coefficient, or empty with fewer than {@value #MIN_GAPS} gaps or a zero mean gap
     */
    public OptionalDouble gapVariation(Instant now, Duration window) {
        long nowMillis = now.toEpochMilli();
        long fromMillis = nowMillis - window.toMillis();
        long[] live = new long[size];
        int count = 0;
        for (int i = 0; i < size; i++) {
            long arrival = arrivalsMillis[i];
            if (arrival > fromMillis && arrival <= nowMillis) {
                live[count++] = arrival;
            }
        }
        if (count < MIN_CAPACITY) {
            return OptionalDouble.empty();
        }
        Arrays.sort(live, 0, count);
        int gaps = count - 1;
        double sum = 0.0;
        for (int i = 1; i < count; i++) {
            sum += live[i] - live[i - 1];
        }
        double mean = sum / gaps;
        if (mean == 0.0) {
            return OptionalDouble.empty();
        }
        double squares = 0.0;
        for (int i = 1; i < count; i++) {
            double deviation = (live[i] - live[i - 1]) - mean;
            squares += deviation * deviation;
        }
        return OptionalDouble.of(Math.sqrt(squares / gaps) / mean);
    }
}
