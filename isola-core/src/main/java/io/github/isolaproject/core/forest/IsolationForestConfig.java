// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

/**
 * Training parameters for {@link IsolationForest}.
 *
 * @param treeCount  number of isolation trees
 * @param sampleSize points drawn without replacement for each tree; capped at the training size
 * @param seed       random seed, so the same data and config always produce the same forest
 */
public record IsolationForestConfig(int treeCount, int sampleSize, long seed) {

    /** Tree count from the original Isolation Forest paper, also scikit-learn's default. */
    public static final int DEFAULT_TREE_COUNT = 100;

    /** Subsample size from the original paper, also scikit-learn's {@code max_samples="auto"} cap. */
    public static final int DEFAULT_SAMPLE_SIZE = 256;

    /** Seed used by {@link #defaults()}. */
    public static final long DEFAULT_SEED = 42L;

    private static final int MIN_TREE_COUNT = 1;
    private static final int MIN_SAMPLE_SIZE = 2;

    public IsolationForestConfig {
        if (treeCount < MIN_TREE_COUNT) {
            throw new IllegalArgumentException("treeCount must be at least " + MIN_TREE_COUNT + ": " + treeCount);
        }
        if (sampleSize < MIN_SAMPLE_SIZE) {
            throw new IllegalArgumentException("sampleSize must be at least " + MIN_SAMPLE_SIZE + ": " + sampleSize);
        }
    }

    /**
     * The paper's defaults: 100 trees of 256 samples, with a fixed seed.
     *
     * @return the default configuration
     */
    public static IsolationForestConfig defaults() {
        return new IsolationForestConfig(DEFAULT_TREE_COUNT, DEFAULT_SAMPLE_SIZE, DEFAULT_SEED);
    }

    /**
     * Returns a copy of this configuration with another seed.
     *
     * @param newSeed the seed to use
     * @return a new configuration
     */
    public IsolationForestConfig withSeed(long newSeed) {
        return new IsolationForestConfig(treeCount, sampleSize, newSeed);
    }
}
