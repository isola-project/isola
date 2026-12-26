// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

/**
 * Maps instants to a fixed ring of equal-width time buckets. A window of {@code count} buckets
 * slides one bucket at a time: at any instant it covers the current bucket and the
 * {@code count - 1} before it.
 *
 * <p>Each slot remembers which bucket (epoch) it holds. When a newer bucket lands on a slot, the
 * caller resets the slot's data; data for a bucket older than the slot's current one is outside
 * the window and is dropped. Not thread-safe.
 */
final class BucketRing {

    /** Marks a slot that has never held a bucket. Real epochs never reach this value. */
    private static final long EMPTY = Long.MIN_VALUE;

    private static final int MIN_BUCKETS = 1;

    private final long widthMillis;
    private final long[] epochs;

    BucketRing(Duration window, int buckets) {
        widthMillis = bucketWidthMillis(window, buckets);
        epochs = new long[buckets];
        Arrays.fill(epochs, EMPTY);
    }

    /**
     * Validates a window and bucket count and returns the bucket width.
     *
     * @param window  total window length, a whole multiple of {@code buckets} milliseconds
     * @param buckets number of buckets, at least 1
     * @return the width of one bucket in milliseconds
     */
    static long bucketWidthMillis(Duration window, int buckets) {
        Objects.requireNonNull(window, "window");
        if (buckets < MIN_BUCKETS) {
            throw new IllegalArgumentException("buckets must be at least " + MIN_BUCKETS + ": " + buckets);
        }
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("window must be positive: " + window);
        }
        long millis = window.toMillis();
        if (millis % buckets != 0) {
            throw new IllegalArgumentException(
                    "window " + window + " is not a whole multiple of " + buckets + " milliseconds");
        }
        return millis / buckets;
    }

    int size() {
        return epochs.length;
    }

    long epochOf(Instant at) {
        return Math.floorDiv(at.toEpochMilli(), widthMillis);
    }

    int slotOf(long epoch) {
        return Math.floorMod(epoch, epochs.length);
    }

    /**
     * Prepares the slot for {@code epoch}.
     *
     * @param epoch bucket epoch from {@link #epochOf(Instant)}
     * @return {@link Claim#CURRENT} if the slot already holds this bucket, {@link Claim#RESET} if
     *         the caller must clear the slot's data first, {@link Claim#STALE} if the bucket is
     *         older than the one the slot holds and the data must be dropped
     */
    Claim claim(long epoch) {
        int slot = slotOf(epoch);
        long held = epochs[slot];
        if (held == epoch) {
            return Claim.CURRENT;
        }
        if (held > epoch) {
            return Claim.STALE;
        }
        epochs[slot] = epoch;
        return Claim.RESET;
    }

    /**
     * Whether a slot holds a bucket inside the window that ends with {@code nowEpoch}.
     *
     * @param slot     slot index
     * @param nowEpoch epoch of the current bucket
     * @return {@code true} if the slot's data counts at {@code nowEpoch}
     */
    boolean isLive(int slot, long nowEpoch) {
        long held = epochs[slot];
        return held != EMPTY && held <= nowEpoch && held > nowEpoch - epochs.length;
    }

    /** Outcome of {@link #claim(long)}. */
    enum Claim {
        CURRENT,
        RESET,
        STALE
    }
}
