// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

/**
 * A trained anomaly detector. Implementations are immutable and safe to call from many threads;
 * retraining produces a new detector instead of changing an existing one.
 */
public interface Detector {

    /**
     * Number of features this detector expects in every vector.
     *
     * @return the feature count, at least 1
     */
    int featureCount();

    /**
     * Scores one feature vector.
     *
     * @param features finite values, exactly {@link #featureCount()} of them
     * @return anomaly score between 0.0 (normal) and 1.0 (anomalous)
     * @throws IllegalArgumentException if the vector has the wrong length or a non-finite value
     */
    double score(double[] features);
}
