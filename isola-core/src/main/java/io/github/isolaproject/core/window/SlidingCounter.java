// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.time.Duration;
import java.time.Instant;

/**
 * Sum of amounts over a sliding time window, kept in a fixed ring of buckets so memory does not
 * grow with traffic. The window advances one bucket at a time, so a sum covers between
 * {@code window - bucketWidth} and {@code window} of history.
 *
 * <p>Amounts older than the window are dropped, including late arrivals. Not thread-safe; see
 * {@link IdentityWindow} for the synchronized container.
 */
public final class SlidingCounter {

    private final BucketRing ring;
    private final long[] counts;

    /**
     * Creates an empty counter.
     *
     * @param window  window length, a whole multiple of {@code buckets} milliseconds
     * @param buckets number of buckets the window is split into, at least 1
     */
    public SlidingCounter(Duration window, int buckets) {
        ring = new BucketRing(window, buckets);
        counts = new long[buckets];
    }

    /**
     * Creates a counter from a spec.
     *
     * @param spec window and bucket count
     */
    public SlidingCounter(CounterSpec spec) {
        this(spec.window(), spec.buckets());
    }

    /**
     * Adds an amount at an instant.
     *
     * @param at     when it happened
     * @param amount amount to add, not negative
     */
    public void add(Instant at, long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("amount must not be negative: " + amount);
        }
        long epoch = ring.epochOf(at);
        switch (ring.claim(epoch)) {
            case STALE -> {
                return;
            }
            case RESET -> counts[ring.slotOf(epoch)] = 0L;
            case CURRENT -> {
                // the slot already holds this bucket
            }
        }
        counts[ring.slotOf(epoch)] += amount;
    }

    /**
     * Sums the amounts in the window that ends at {@code now}.
     *
     * @param now end of the window
     * @return the sum, zero when nothing is in the window
     */
    public long sum(Instant now) {
        long nowEpoch = ring.epochOf(now);
        long total = 0L;
        for (int slot = 0; slot < ring.size(); slot++) {
            if (ring.isLive(slot, nowEpoch)) {
                total += counts[slot];
            }
        }
        return total;
    }
}
