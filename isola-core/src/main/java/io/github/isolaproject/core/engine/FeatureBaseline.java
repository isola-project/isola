// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import io.github.isolaproject.core.Contribution;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Per-feature median and spread of a training sample, used to explain a score in developer terms:
 * "distinctObjectIds.10m: 214 (baseline median 3)". Deviations are robust z-scores: distance from
 * the median divided by the median absolute deviation (MAD) scaled to a standard deviation.
 *
 * <p>Many behavioral features are almost always zero (failed logins, for example), so their MAD is
 * zero. Then the mean absolute deviation is used, and if that is zero too, any departure from the
 * constant baseline gets the maximum deviation. Immutable.
 */
final class FeatureBaseline {

    /** Scales a MAD to a standard deviation for normally distributed data. */
    static final double MAD_TO_SIGMA = 1.4826;

    /** Scales a mean absolute deviation to a standard deviation for normally distributed data. */
    static final double MEAN_ABSOLUTE_TO_SIGMA = Math.sqrt(Math.PI / 2);

    /** Deviations are capped so they stay finite and comparable. */
    static final double MAX_DEVIATION = 100.0;

    private final List<String> names;
    private final double[] medians;
    private final double[] scales;

    private FeatureBaseline(List<String> names, double[] medians, double[] scales) {
        this.names = names;
        this.medians = medians;
        this.scales = scales;
    }

    /**
     * Computes the baseline of a training sample.
     *
     * @param names  feature names, one per vector position
     * @param sample training vectors, at least one
     * @return the baseline
     */
    static FeatureBaseline fit(List<String> names, List<double[]> sample) {
        if (sample.isEmpty()) {
            throw new IllegalArgumentException("sample must not be empty");
        }
        int features = names.size();
        double[] medians = new double[features];
        double[] scales = new double[features];
        double[] column = new double[sample.size()];
        for (int f = 0; f < features; f++) {
            for (int i = 0; i < column.length; i++) {
                column[i] = sample.get(i)[f];
            }
            double median = median(column);
            double absoluteSum = 0.0;
            for (int i = 0; i < column.length; i++) {
                column[i] = Math.abs(column[i] - median);
                absoluteSum += column[i];
            }
            double mad = median(column);
            medians[f] = median;
            scales[f] = mad > 0.0
                    ? mad * MAD_TO_SIGMA
                    : absoluteSum / column.length * MEAN_ABSOLUTE_TO_SIGMA;
        }
        return new FeatureBaseline(List.copyOf(names), medians, scales);
    }

    /**
     * The training median of one feature.
     *
     * @param feature vector position
     * @return the median
     */
    double median(int feature) {
        return medians[feature];
    }

    /**
     * Robust z-score of a value, capped at {@link #MAX_DEVIATION}.
     *
     * @param feature vector position
     * @param value   observed value
     * @return the signed deviation; zero at the median
     */
    double deviation(int feature, double value) {
        double distance = value - medians[feature];
        if (distance == 0.0) {
            return 0.0;
        }
        if (scales[feature] == 0.0) {
            return Math.copySign(MAX_DEVIATION, distance);
        }
        return Math.clamp(distance / scales[feature], -MAX_DEVIATION, MAX_DEVIATION);
    }

    /**
     * The features that depart most from the baseline, largest first. Features at their median
     * are left out.
     *
     * @param features a feature vector
     * @param limit    most contributions to return
     * @return up to {@code limit} contributions
     */
    List<Contribution> explain(double[] features, int limit) {
        List<Contribution> all = new ArrayList<>(features.length);
        for (int f = 0; f < features.length; f++) {
            double deviation = deviation(f, features[f]);
            if (deviation != 0.0) {
                all.add(new Contribution(names.get(f), features[f], medians[f], deviation));
            }
        }
        all.sort(Comparator.comparingDouble((Contribution c) -> Math.abs(c.deviation())).reversed());
        return List.copyOf(all.subList(0, Math.min(limit, all.size())));
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        int half = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[half] : (sorted[half - 1] + sorted[half]) / 2;
    }
}
