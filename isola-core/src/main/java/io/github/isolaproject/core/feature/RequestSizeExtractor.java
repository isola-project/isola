// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import java.util.List;

/**
 * This request's size relative to the median request size of its endpoint group:
 * {@code (bytes + 1) / (median + 1)}, so empty requests and empty baselines stay finite. The only
 * per-request feature. Targets resource abuse (oversized queries and payloads).
 */
public final class RequestSizeExtractor implements FeatureExtractor {

    /** Request size divided by the endpoint group's median request size. */
    public static final String REQUEST_SIZE_RATIO = "requestSizeRatio";

    /** Reported before the endpoint group has a baseline. */
    public static final double NEUTRAL_RATIO = 1.0;

    /** Added to both sides of the ratio so zero sizes stay finite. */
    private static final double SMOOTHING_BYTES = 1.0;

    @Override
    public List<String> featureNames() {
        return List.of(REQUEST_SIZE_RATIO);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        if (context.endpoint().count() == 0) {
            return new double[] {NEUTRAL_RATIO};
        }
        double median = context.endpoint().medianRequestBytes();
        return new double[] {(incoming.requestBytes() + SMOOTHING_BYTES) / (median + SMOOTHING_BYTES)};
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        context.endpoint().recordRequestBytes(completed.requestBytes());
    }
}
