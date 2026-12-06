// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

import io.github.isolaproject.core.Detector;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * A pure-Java Isolation Forest (Liu, Ting and Zhou, 2008), with no native code and no runtime
 * dependency beyond the Log4j API.
 *
 * <p>The anomaly score of a point x is {@code s(x, n) = 2^(-E(h(x)) / c(n))}, where h(x) is the
 * path length that isolates x in one tree, E(h(x)) its mean over the trees, n the subsample size
 * and c(n) the {@linkplain AveragePathLength average path length}. Scores near 1 are anomalous;
 * scores well below 0.5 are normal. Scoring matches scikit-learn's {@code -score_samples} for the
 * same trees, which the parity tests check.
 *
 * <p>Instances are immutable and thread-safe.
 */
public final class IsolationForest implements Detector {

    private static final Logger LOG = LogManager.getLogger(IsolationForest.class);

    /** Fewer than two points cannot be isolated, and c(n) would be zero. */
    static final int MIN_TRAINING_POINTS = 2;

    private static final double SCORE_BASE = 2.0;

    private final IsolationTree[] trees;
    private final int featureCount;
    private final int sampleSize;
    private final double normalizer;

    private IsolationForest(IsolationTree[] trees, int featureCount, int sampleSize) {
        this.trees = trees;
        this.featureCount = featureCount;
        this.sampleSize = sampleSize;
        this.normalizer = AveragePathLength.of(sampleSize);
    }

    /**
     * Trains a forest. The input is copied, so later changes to it do not affect the forest.
     *
     * @param points training points: at least two, all with the same number of finite values
     * @param config training parameters
     * @return the trained forest
     * @throws IllegalArgumentException if the points are too few, ragged or not finite
     */
    public static IsolationForest fit(List<double[]> points, IsolationForestConfig config) {
        Objects.requireNonNull(points, "points");
        Objects.requireNonNull(config, "config");
        double[][] data = copyAndValidate(points);
        int dimensions = data[0].length;
        int effectiveSampleSize = Math.min(config.sampleSize(), data.length);
        int heightLimit = heightLimit(effectiveSampleSize);

        SplittableRandom root = new SplittableRandom(config.seed());
        IsolationTree[] trees = new IsolationTree[config.treeCount()];
        for (int t = 0; t < trees.length; t++) {
            SplittableRandom treeRandom = root.split();
            int[] rows = sampleWithoutReplacement(data.length, effectiveSampleSize, treeRandom);
            trees[t] = new IsolationTreeBuilder(data, dimensions, rows.length, heightLimit, treeRandom).build(rows);
        }

        LOG.debug("Trained isolation forest: trees={}, sampleSize={}, features={}, trainingPoints={}",
                trees.length, effectiveSampleSize, dimensions, data.length);
        return new IsolationForest(trees, dimensions, effectiveSampleSize);
    }

    /**
     * Builds a forest from trees grown elsewhere, for example exported from scikit-learn. Used by
     * the parity tests and, later, by model import.
     */
    static IsolationForest fromTrees(List<IsolationTree> trees, int featureCount, int sampleSize) {
        if (trees.isEmpty()) {
            throw new IllegalArgumentException("at least one tree is required");
        }
        if (featureCount < 1 || sampleSize < MIN_TRAINING_POINTS) {
            throw new IllegalArgumentException("invalid featureCount or sampleSize");
        }
        for (IsolationTree tree : trees) {
            if (tree.maxFeatureIndex() >= featureCount) {
                throw new IllegalArgumentException("tree reads a feature beyond featureCount " + featureCount);
            }
        }
        return new IsolationForest(trees.toArray(IsolationTree[]::new), featureCount, sampleSize);
    }

    @Override
    public int featureCount() {
        return featureCount;
    }

    /**
     * Subsample size each tree was grown from, n in c(n).
     *
     * @return the effective sample size
     */
    public int sampleSize() {
        return sampleSize;
    }

    /**
     * Number of trees in the forest.
     *
     * @return the tree count
     */
    public int treeCount() {
        return trees.length;
    }

    @Override
    public double score(double[] features) {
        Objects.requireNonNull(features, "features");
        if (features.length != featureCount) {
            throw new IllegalArgumentException(
                    "expected " + featureCount + " features but got " + features.length);
        }
        for (double value : features) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("features must be finite: " + value);
            }
        }
        double totalPathLength = 0.0;
        for (IsolationTree tree : trees) {
            totalPathLength += tree.pathLength(features);
        }
        double meanPathLength = totalPathLength / trees.length;
        return Math.pow(SCORE_BASE, -meanPathLength / normalizer);
    }

    /** Height limit ceil(log2(n)) from the paper; trees stop growing there. */
    static int heightLimit(int sampleSize) {
        int size = Math.max(sampleSize, MIN_TRAINING_POINTS);
        // ceil(log2(size)) for size >= 2, computed exactly with integer arithmetic.
        return Integer.SIZE - Integer.numberOfLeadingZeros(size - 1);
    }

    private static double[][] copyAndValidate(List<double[]> points) {
        if (points.size() < MIN_TRAINING_POINTS) {
            throw new IllegalArgumentException(
                    "at least " + MIN_TRAINING_POINTS + " training points are required, got " + points.size());
        }
        double[][] data = new double[points.size()][];
        int dimensions = -1;
        for (int i = 0; i < data.length; i++) {
            double[] point = Objects.requireNonNull(points.get(i), "point " + i);
            if (point.length == 0) {
                throw new IllegalArgumentException("point " + i + " has no features");
            }
            if (dimensions < 0) {
                dimensions = point.length;
            } else if (point.length != dimensions) {
                throw new IllegalArgumentException(
                        "point " + i + " has " + point.length + " features, expected " + dimensions);
            }
            for (double value : point) {
                if (!Double.isFinite(value)) {
                    throw new IllegalArgumentException("point " + i + " has a non-finite value: " + value);
                }
            }
            data[i] = point.clone();
        }
        return data;
    }

    /** Partial Fisher-Yates shuffle: the first {@code count} entries are a uniform sample. */
    private static int[] sampleWithoutReplacement(int population, int count, SplittableRandom random) {
        int[] indices = new int[population];
        for (int i = 0; i < population; i++) {
            indices[i] = i;
        }
        for (int i = 0; i < count; i++) {
            int pick = i + random.nextInt(population - i);
            int swap = indices[i];
            indices[i] = indices[pick];
            indices[pick] = swap;
        }
        int[] sample = new int[count];
        System.arraycopy(indices, 0, sample, 0, count);
        return sample;
    }
}
