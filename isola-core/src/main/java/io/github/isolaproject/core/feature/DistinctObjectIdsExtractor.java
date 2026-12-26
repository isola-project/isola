// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.DistinctSpec;
import java.util.List;

/**
 * Distinct object IDs the identity requested in the request's endpoint group over 10 minutes.
 * Targets object-ID enumeration (BOLA probing).
 */
public final class DistinctObjectIdsExtractor implements FeatureExtractor {

    /** Distinct object IDs in this endpoint group in the last 10 minutes. */
    public static final String DISTINCT_OBJECT_IDS_10M = "distinctObjectIds.10m";

    private static final DistinctSpec OBJECT_IDS = Windows.tenMinuteDistinct(DISTINCT_OBJECT_IDS_10M);

    @Override
    public List<String> featureNames() {
        return List.of(DISTINCT_OBJECT_IDS_10M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        return new double[] {context.identity().distinct(OBJECT_IDS, incoming.endpointGroup(), incoming.timestamp())};
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        if (completed.objectId() != null) {
            context.identity().addDistinct(
                    OBJECT_IDS, completed.endpointGroup(), completed.objectId(), completed.timestamp());
        }
    }
}
