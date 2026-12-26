// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * A uniform random sample of fixed size over all vectors added since the last reset (reservoir
 * sampling, Vitter's Algorithm R). Spanning a whole learning or retraining period, rather than
 * keeping only the latest vectors, keeps daily and weekly patterns in the training data. Not
 * thread-safe.
 */
final class TrainingReservoir {

    private final double[][] vectors;
    private final SplittableRandom random;
    private int size;
    private long seen;

    TrainingReservoir(int capacity, long seed) {
        vectors = new double[capacity][];
        random = new SplittableRandom(seed);
    }

    void add(double[] vector) {
        seen++;
        if (size < vectors.length) {
            vectors[size++] = vector;
            return;
        }
        long slot = random.nextLong(seen);
        if (slot < vectors.length) {
            vectors[(int) slot] = vector;
        }
    }

    int size() {
        return size;
    }

    long seen() {
        return seen;
    }

    List<double[]> snapshot() {
        List<double[]> copy = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            copy.add(vectors[i]);
        }
        return copy;
    }

    void reset() {
        for (int i = 0; i < size; i++) {
            vectors[i] = null;
        }
        size = 0;
        seen = 0;
    }
}
