// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;

/**
 * Approximate number of distinct items over a sliding time window. The window is split into
 * sub-windows, each with its own {@link HyperLogLog}; an estimate merges the live sub-windows, so
 * an item seen in several of them counts once and items age out a sub-window at a time.
 *
 * <p>Memory is fixed: {@code subWindows * 2^precision} bytes plus one scratch sketch. Not
 * thread-safe; see {@link IdentityWindow} for the synchronized container.
 */
public final class SlidingDistinctCounter {

    private final BucketRing ring;
    private final HyperLogLog[] sketches;
    private final byte[] scratch;

    /**
     * Creates an empty counter.
     *
     * @param window     window length, a whole multiple of {@code subWindows} milliseconds
     * @param subWindows number of sub-windows, at least 1
     * @param precision  HyperLogLog precision of each sub-window
     */
    public SlidingDistinctCounter(Duration window, int subWindows, int precision) {
        HyperLogLog.requireValidPrecision(precision);
        ring = new BucketRing(window, subWindows);
        sketches = new HyperLogLog[subWindows];
        for (int i = 0; i < subWindows; i++) {
            sketches[i] = new HyperLogLog(precision);
        }
        scratch = new byte[1 << precision];
    }

    /**
     * Creates a counter from a spec.
     *
     * @param spec window, sub-window count and precision
     */
    public SlidingDistinctCounter(DistinctSpec spec) {
        this(spec.window(), spec.subWindows(), spec.precision());
    }

    /**
     * Records an item seen at an instant.
     *
     * @param at   when it was seen
     * @param item the item; equal strings count once per window
     */
    public void add(Instant at, String item) {
        long epoch = ring.epochOf(at);
        HyperLogLog sketch = sketches[ring.slotOf(epoch)];
        switch (ring.claim(epoch)) {
            case STALE -> {
                return;
            }
            case RESET -> sketch.clear();
            case CURRENT -> {
                // the slot already holds this sub-window
            }
        }
        sketch.add(item);
    }

    /**
     * Estimates the distinct items in the window that ends at {@code now}.
     *
     * @param now end of the window
     * @return the estimate, zero when nothing is in the window
     */
    public long estimate(Instant now) {
        long nowEpoch = ring.epochOf(now);
        Arrays.fill(scratch, (byte) 0);
        for (int slot = 0; slot < ring.size(); slot++) {
            if (ring.isLive(slot, nowEpoch)) {
                sketches[slot].mergeInto(scratch);
            }
        }
        return HyperLogLog.estimate(scratch);
    }
}
