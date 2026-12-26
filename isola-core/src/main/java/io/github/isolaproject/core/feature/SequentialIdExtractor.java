// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.CounterSpec;
import java.util.List;

/**
 * Share of numeric object IDs, over 10 minutes, that are one more or one less than the previous
 * ID the identity requested in the same endpoint group. Walking {@code 1001, 1002, 1003...} gives
 * a ratio near 1; normal use is near 0. Non-numeric IDs (UUIDs, slugs) are not counted. Targets
 * object-ID enumeration.
 */
public final class SequentialIdExtractor implements FeatureExtractor {

    /** Share of sequential numeric object IDs in the last 10 minutes. */
    public static final String SEQUENTIAL_ID_RATIO_10M = "sequentialIdRatio.10m";

    /** Longest digit string parsed as a number; 18 digits always fit in a {@code long}. */
    private static final int MAX_DIGITS = 18;

    private static final CounterSpec SEQUENTIAL = Windows.tenMinuteCounter("sequentialIds.10m");
    private static final CounterSpec NUMERIC = Windows.tenMinuteCounter("numericIds.10m");

    @Override
    public List<String> featureNames() {
        return List.of(SEQUENTIAL_ID_RATIO_10M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        long numeric = context.identity().sum(NUMERIC, incoming.timestamp());
        long sequential = context.identity().sum(SEQUENTIAL, incoming.timestamp());
        return new double[] {numeric == 0 ? 0.0 : (double) sequential / numeric};
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        String objectId = completed.objectId();
        if (objectId == null || !isNumeric(objectId)) {
            return;
        }
        boolean adjacent = context.identity()
                .recordSequence(completed.endpointGroup(), Long.parseLong(objectId), completed.timestamp());
        context.identity().add(NUMERIC, completed.timestamp(), 1L);
        if (adjacent) {
            context.identity().add(SEQUENTIAL, completed.timestamp(), 1L);
        }
    }

    /** Plain decimal digits only, so parsing never throws. */
    static boolean isNumeric(String value) {
        if (value.length() > MAX_DIGITS) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
