// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

import java.util.Arrays;
import java.util.SplittableRandom;

/**
 * Grows one isolation tree from a subsample, following Liu, Ting and Zhou (2008): at each node,
 * pick a random feature that is not constant within the node, split at a uniformly random value
 * between its minimum and maximum, and stop at the height limit or when one point is left.
 *
 * <p>Not thread-safe; each tree gets its own builder and its own random stream.
 */
final class IsolationTreeBuilder {

    private static final int NO_CHILD = -1;
    private static final int MIN_POINTS_TO_SPLIT = 2;
    private static final int MAX_NODES_PER_POINT = 2;

    private final double[][] data;
    private final int featureCount;
    private final int heightLimit;
    private final SplittableRandom random;

    private final int[] feature;
    private final double[] threshold;
    private final int[] left;
    private final int[] right;
    private final double[] leafPathLength;
    private final int[] featureOrder;
    private int nodeCount;

    IsolationTreeBuilder(double[][] data, int featureCount, int pointCount, int heightLimit, SplittableRandom random) {
        this.data = data;
        this.featureCount = featureCount;
        this.heightLimit = heightLimit;
        this.random = random;
        // Every split produces two non-empty children, so a tree over p points has at most 2p - 1 nodes.
        int maxNodes = MAX_NODES_PER_POINT * pointCount - 1;
        this.feature = new int[maxNodes];
        this.threshold = new double[maxNodes];
        this.left = new int[maxNodes];
        this.right = new int[maxNodes];
        this.leafPathLength = new double[maxNodes];
        this.featureOrder = new int[featureCount];
    }

    /** Builds the tree over {@code rows}, which is reordered in place. */
    IsolationTree build(int[] rows) {
        grow(rows, 0, rows.length, 0);
        return new IsolationTree(
                Arrays.copyOf(feature, nodeCount),
                Arrays.copyOf(threshold, nodeCount),
                Arrays.copyOf(left, nodeCount),
                Arrays.copyOf(right, nodeCount),
                Arrays.copyOf(leafPathLength, nodeCount));
    }

    private int grow(int[] rows, int from, int to, int depth) {
        int node = nodeCount++;
        int size = to - from;
        int splitFeature = size < MIN_POINTS_TO_SPLIT || depth >= heightLimit
                ? IsolationTree.LEAF
                : pickNonConstantFeature(rows, from, to);
        if (splitFeature == IsolationTree.LEAF) {
            makeLeaf(node, depth, size);
            return node;
        }

        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (int i = from; i < to; i++) {
            double value = data[rows[i]][splitFeature];
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        // Uniform in [min, max); clamped below max so the right child is never empty after rounding.
        double split = Math.min(min + random.nextDouble() * (max - min), Math.nextDown(max));
        split = Math.max(split, min);

        int boundary = partition(rows, from, to, splitFeature, split);
        feature[node] = splitFeature;
        threshold[node] = split;
        left[node] = grow(rows, from, boundary, depth + 1);
        right[node] = grow(rows, boundary, to, depth + 1);
        return node;
    }

    private void makeLeaf(int node, int depth, int size) {
        feature[node] = IsolationTree.LEAF;
        threshold[node] = 0.0;
        left[node] = NO_CHILD;
        right[node] = NO_CHILD;
        leafPathLength[node] = depth + AveragePathLength.of(size);
    }

    /** Tries features in random order and returns the first one with more than one value. */
    private int pickNonConstantFeature(int[] rows, int from, int to) {
        for (int f = 0; f < featureCount; f++) {
            featureOrder[f] = f;
        }
        for (int remaining = featureCount; remaining > 0; remaining--) {
            int pick = random.nextInt(remaining);
            int candidate = featureOrder[pick];
            featureOrder[pick] = featureOrder[remaining - 1];
            if (!isConstant(rows, from, to, candidate)) {
                return candidate;
            }
        }
        return IsolationTree.LEAF;
    }

    private boolean isConstant(int[] rows, int from, int to, int column) {
        double first = data[rows[from]][column];
        for (int i = from + 1; i < to; i++) {
            if (data[rows[i]][column] != first) {
                return false;
            }
        }
        return true;
    }

    /** Moves rows with {@code value <= split} to the front; returns the index of the first other row. */
    private int partition(int[] rows, int from, int to, int column, double split) {
        int boundary = from;
        for (int i = from; i < to; i++) {
            if (data[rows[i]][column] <= split) {
                int swap = rows[boundary];
                rows[boundary] = rows[i];
                rows[i] = swap;
                boundary++;
            }
        }
        return boundary;
    }
}
