// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import java.util.List;

/**
 * Coefficient of variation of the gaps between the identity's requests over the last minute.
 * Scripted clients send at near-constant intervals (close to 0); people are bursty. Targets
 * scripted clients of every attack class.
 */
public final class InterArrivalExtractor implements FeatureExtractor {

    /** Coefficient of variation of inter-arrival gaps in the last minute. */
    public static final String INTER_ARRIVAL_CV_1M = "interArrivalCv.1m";

    /**
     * Reported when there are too few requests to measure: the coefficient of variation of
     * random (Poisson) arrivals, so it reads as neither scripted nor unusually bursty.
     */
    public static final double NEUTRAL_CV = 1.0;

    @Override
    public List<String> featureNames() {
        return List.of(INTER_ARRIVAL_CV_1M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        return new double[] {
            context.identity().arrivalGapVariation(incoming.timestamp(), Windows.ONE_MINUTE).orElse(NEUTRAL_CV)
        };
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        context.identity().recordArrival(completed.timestamp());
    }
}
