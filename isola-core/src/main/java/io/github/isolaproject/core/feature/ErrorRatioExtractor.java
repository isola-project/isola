// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.CounterSpec;
import java.util.List;

/**
 * Share of the identity's completed requests over 10 minutes that ended in 401, 403 or 404.
 * Probing for objects or credentials produces many of these. Targets enumeration and credential
 * stuffing.
 */
public final class ErrorRatioExtractor implements FeatureExtractor {

    /** Share of 401, 403 and 404 responses in the last 10 minutes. */
    public static final String DENIED_OR_MISSING_RATIO_10M = "deniedOrMissingRatio.10m";

    private static final int UNAUTHORIZED = 401;
    private static final int FORBIDDEN = 403;
    private static final int NOT_FOUND = 404;

    private static final CounterSpec DENIED_OR_MISSING = Windows.tenMinuteCounter("deniedOrMissing.10m");
    private static final CounterSpec COMPLETED = Windows.tenMinuteCounter("completed.10m");

    @Override
    public List<String> featureNames() {
        return List.of(DENIED_OR_MISSING_RATIO_10M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        long completed = context.identity().sum(COMPLETED, incoming.timestamp());
        long denied = context.identity().sum(DENIED_OR_MISSING, incoming.timestamp());
        return new double[] {completed == 0 ? 0.0 : (double) denied / completed};
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        context.identity().add(COMPLETED, completed.timestamp(), 1L);
        int status = completed.status();
        if (status == UNAUTHORIZED || status == FORBIDDEN || status == NOT_FOUND) {
            context.identity().add(DENIED_OR_MISSING, completed.timestamp(), 1L);
        }
    }
}
