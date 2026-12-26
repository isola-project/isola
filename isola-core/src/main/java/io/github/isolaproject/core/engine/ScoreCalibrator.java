// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import java.util.Arrays;

/**
 * Collects the first shadow scores of a model and places the flag threshold at a quantile of them,
 * so the flag rate in shadow mode is about {@code 1 - quantile}. Not thread-safe.
 */
final class ScoreCalibrator {

    private final double quantile;
    private final double[] scores;
    private int count;

    ScoreCalibrator(int size, double quantile) {
        this.quantile = quantile;
        scores = new double[size];
    }

    /**
     * Adds a score until the calibrator is full; later scores are ignored.
     *
     * @param score a shadow score
     * @return {@code true} exactly once, when this score fills the calibrator
     */
    boolean add(double score) {
        if (count == scores.length) {
            return false;
        }
        scores[count++] = score;
        return count == scores.length;
    }

    /**
     * The quantile of the collected scores (nearest rank). Call only once full.
     *
     * @return the threshold
     */
    double threshold() {
        if (count < scores.length) {
            throw new IllegalStateException("calibration incomplete: " + count + " of " + scores.length);
        }
        double[] sorted = scores.clone();
        Arrays.sort(sorted);
        int rank = (int) Math.ceil(quantile * sorted.length);
        return sorted[Math.clamp(rank - 1, 0, sorted.length - 1)];
    }

    /**
     * Share of the collected scores strictly above a threshold, the rule a model flags by.
     *
     * @param threshold a flag threshold
     * @return between 0 and 1; 0 when no scores were collected
     */
    double shareAbove(double threshold) {
        if (count == 0) {
            return 0.0;
        }
        int above = 0;
        for (int i = 0; i < count; i++) {
            if (scores[i] > threshold) {
                above++;
            }
        }
        return (double) above / count;
    }
}
