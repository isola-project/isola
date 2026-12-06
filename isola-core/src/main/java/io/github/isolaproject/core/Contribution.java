// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import java.util.Objects;

/**
 * One feature's share of an assessment, used to explain a score in developer terms, for example
 * "distinct account IDs in 10 min: 214 (baseline median 3)".
 *
 * @param feature        feature name as reported by its extractor
 * @param observed       value observed for this request's identity
 * @param baselineMedian median of the feature in the training sample
 * @param deviation      robust z-score of {@code observed} against the baseline
 */
public record Contribution(String feature, double observed, double baselineMedian, double deviation) {

    public Contribution {
        Objects.requireNonNull(feature, "feature");
        if (feature.isBlank()) {
            throw new IllegalArgumentException("feature must not be blank");
        }
        requireFinite("observed", observed);
        requireFinite("baselineMedian", baselineMedian);
        requireFinite("deviation", deviation);
    }

    private static void requireFinite(String name, double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite: " + value);
        }
    }
}
