// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

/**
 * One immutable isolation tree, stored as flat arrays so scoring is a tight loop with no object
 * traversal. Node 0 is the root. A point goes to the left child when
 * {@code x[feature] <= threshold}, the same rule scikit-learn uses.
 */
final class IsolationTree {

    /** Marker in {@code feature} for a leaf node. */
    static final int LEAF = -1;

    private static final int ROOT = 0;

    private final int[] feature;
    private final double[] threshold;
    private final int[] left;
    private final int[] right;
    private final double[] leafPathLength;

    /**
     * Creates a tree from its node arrays. All arrays have one entry per node; for a leaf,
     * {@code feature} is {@link #LEAF} and {@code leafPathLength} holds depth + c(leaf size).
     */
    IsolationTree(int[] feature, double[] threshold, int[] left, int[] right, double[] leafPathLength) {
        int nodeCount = feature.length;
        if (nodeCount == 0 || threshold.length != nodeCount || left.length != nodeCount
                || right.length != nodeCount || leafPathLength.length != nodeCount) {
            throw new IllegalArgumentException("tree arrays must be non-empty and of equal length");
        }
        for (int node = 0; node < nodeCount; node++) {
            if (feature[node] != LEAF && !isChild(left[node], node, nodeCount)) {
                throw new IllegalArgumentException("invalid left child at node " + node);
            }
            if (feature[node] != LEAF && !isChild(right[node], node, nodeCount)) {
                throw new IllegalArgumentException("invalid right child at node " + node);
            }
        }
        this.feature = feature.clone();
        this.threshold = threshold.clone();
        this.left = left.clone();
        this.right = right.clone();
        this.leafPathLength = leafPathLength.clone();
    }

    /**
     * Path length of {@code point}: the depth of the leaf it lands in, plus c(n) for the points
     * that leaf still held when growth stopped.
     */
    double pathLength(double[] point) {
        int node = ROOT;
        while (feature[node] != LEAF) {
            node = point[feature[node]] <= threshold[node] ? left[node] : right[node];
        }
        return leafPathLength[node];
    }

    /** Highest feature index any split reads, or {@link #LEAF} for a single-leaf tree. */
    int maxFeatureIndex() {
        int max = LEAF;
        for (int f : feature) {
            max = Math.max(max, f);
        }
        return max;
    }

    int nodeCount() {
        return feature.length;
    }

    /** Children always come after their parent, which also rules out cycles. */
    private static boolean isChild(int child, int parent, int nodeCount) {
        return child > parent && child < nodeCount;
    }
}
