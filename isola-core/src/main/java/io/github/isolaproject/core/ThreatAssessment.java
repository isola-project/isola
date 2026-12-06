// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import java.util.List;
import java.util.Objects;

/**
 * The result of assessing one request.
 *
 * @param score      anomaly score between 0.0 (normal) and 1.0 (anomalous)
 * @param verdict    what Isola decided to do
 * @param mode       mode of the endpoint group when the request was assessed
 * @param topReasons features that contributed most, largest first; may be empty
 */
public record ThreatAssessment(double score, Verdict verdict, Mode mode, List<Contribution> topReasons) {

    private static final double MIN_SCORE = 0.0;
    private static final double MAX_SCORE = 1.0;

    public ThreatAssessment {
        if (!(score >= MIN_SCORE && score <= MAX_SCORE)) {
            throw new IllegalArgumentException("score must be between "
                    + MIN_SCORE + " and " + MAX_SCORE + ": " + score);
        }
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(mode, "mode");
        topReasons = List.copyOf(Objects.requireNonNull(topReasons, "topReasons"));
        if (!mode.mayEnforce() && (verdict instanceof Verdict.Throttle || verdict instanceof Verdict.Block)) {
            throw new IllegalArgumentException("mode " + mode + " cannot produce verdict " + verdict);
        }
    }
}
