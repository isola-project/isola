// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

/**
 * The normalising term c(n) of the Isolation Forest paper: the average path length of an
 * unsuccessful search in a binary search tree of n points,
 * {@code c(n) = 2 H(n - 1) - 2 (n - 1) / n}, with the harmonic number approximated as
 * {@code H(i) = ln(i) + γ}. The formula and its special cases match scikit-learn, so scores can be
 * compared one to one.
 */
public final class AveragePathLength {

    private static final double EULER_MASCHERONI = 0.5772156649015329;
    private static final double HARMONIC_FACTOR = 2.0;
    private static final long SINGLE_POINT = 1L;
    private static final long TWO_POINTS = 2L;
    private static final double TWO_POINTS_PATH_LENGTH = 1.0;
    private static final double NO_PATH = 0.0;

    private AveragePathLength() {
    }

    /**
     * Returns c(n).
     *
     * @param pointCount number of points, n
     * @return 0 for n of 0 or 1, 1 for n of 2, otherwise the approximation above
     */
    public static double of(long pointCount) {
        if (pointCount <= SINGLE_POINT) {
            return NO_PATH;
        }
        if (pointCount == TWO_POINTS) {
            return TWO_POINTS_PATH_LENGTH;
        }
        double n = pointCount;
        double nMinusOne = n - SINGLE_POINT;
        return HARMONIC_FACTOR * (Math.log(nMinusOne) + EULER_MASCHERONI) - HARMONIC_FACTOR * nMinusOne / n;
    }
}
