// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.util.Arrays;

/**
 * Baseline statistics of one endpoint group, shared by all identities: the median request size,
 * estimated in constant memory with the P² algorithm (Jain and Chlamtac, 1985). The estimate
 * covers every observation so far; retraining starts a new baseline.
 *
 * <p>Thread-safe.
 */
public final class EndpointStats {

    private static final int MARKERS = 5;
    private static final int MIDDLE = 2;
    private static final double QUANTILE = 0.5;

    /** Marker heights: estimates of the minimum, the 25th, 50th and 75th percentiles and the maximum. */
    private final double[] heights = new double[MARKERS];

    /** Actual marker positions, 1-based ranks. */
    private final double[] positions = new double[MARKERS];

    /** Desired marker positions. */
    private final double[] desired = new double[MARKERS];

    /** Increments of the desired positions per observation. */
    private final double[] increments = {0.0, QUANTILE / 2, QUANTILE, (1 + QUANTILE) / 2, 1.0};

    private long count;

    /**
     * Records the size of one request.
     *
     * @param requestBytes request size in bytes, not negative
     */
    public synchronized void recordRequestBytes(long requestBytes) {
        if (requestBytes < 0) {
            throw new IllegalArgumentException("requestBytes must not be negative: " + requestBytes);
        }
        double value = requestBytes;
        if (count < MARKERS) {
            heights[(int) count] = value;
            count++;
            if (count == MARKERS) {
                initialiseMarkers();
            }
            return;
        }
        count++;
        int cell = cellOf(value);
        for (int i = cell + 1; i < MARKERS; i++) {
            positions[i]++;
        }
        for (int i = 0; i < MARKERS; i++) {
            desired[i] += increments[i];
        }
        for (int i = 1; i < MARKERS - 1; i++) {
            adjust(i);
        }
    }

    /**
     * Number of requests recorded.
     *
     * @return the count
     */
    public synchronized long count() {
        return count;
    }

    /**
     * Estimated median request size.
     *
     * @return the median in bytes, or {@link Double#NaN} before the first request
     */
    public synchronized double medianRequestBytes() {
        if (count == 0) {
            return Double.NaN;
        }
        if (count < MARKERS) {
            double[] seen = Arrays.copyOf(heights, (int) count);
            Arrays.sort(seen);
            int half = seen.length / 2;
            return seen.length % 2 == 1 ? seen[half] : (seen[half - 1] + seen[half]) / 2;
        }
        return heights[MIDDLE];
    }

    private void initialiseMarkers() {
        Arrays.sort(heights);
        for (int i = 0; i < MARKERS; i++) {
            positions[i] = i + 1;
        }
        desired[0] = 1;
        desired[1] = 1 + 2 * QUANTILE;
        desired[2] = 1 + 4 * QUANTILE;
        desired[3] = 3 + 2 * QUANTILE;
        desired[4] = MARKERS;
    }

    /** Finds the cell the value falls into, stretching the extreme markers if needed. */
    private int cellOf(double value) {
        if (value < heights[0]) {
            heights[0] = value;
            return 0;
        }
        if (value >= heights[MARKERS - 1]) {
            heights[MARKERS - 1] = value;
            return MARKERS - 2;
        }
        int cell = 0;
        while (value >= heights[cell + 1]) {
            cell++;
        }
        return cell;
    }

    private void adjust(int i) {
        double offset = desired[i] - positions[i];
        boolean roomAbove = positions[i + 1] - positions[i] > 1;
        boolean roomBelow = positions[i - 1] - positions[i] < -1;
        if ((offset >= 1 && roomAbove) || (offset <= -1 && roomBelow)) {
            int step = offset > 0 ? 1 : -1;
            double candidate = parabolic(i, step);
            heights[i] = heights[i - 1] < candidate && candidate < heights[i + 1] ? candidate : linear(i, step);
            positions[i] += step;
        }
    }

    private double parabolic(int i, int step) {
        double below = positions[i] - positions[i - 1];
        double above = positions[i + 1] - positions[i];
        return heights[i] + step / (positions[i + 1] - positions[i - 1])
                * ((below + step) * (heights[i + 1] - heights[i]) / above
                        + (above - step) * (heights[i] - heights[i - 1]) / below);
    }

    private double linear(int i, int step) {
        return heights[i] + step * (heights[i + step] - heights[i]) / (positions[i + step] - positions[i]);
    }
}
