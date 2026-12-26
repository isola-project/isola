// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.CounterSpec;
import java.util.List;

/** Response bytes sent to the identity over 10 minutes. Targets scraping and bulk harvesting. */
public final class ResponseBytesExtractor implements FeatureExtractor {

    /** Response bytes in the last 10 minutes. */
    public static final String RESPONSE_BYTES_10M = "responseBytes.10m";

    private static final CounterSpec RESPONSE_BYTES = Windows.tenMinuteCounter(RESPONSE_BYTES_10M);

    @Override
    public List<String> featureNames() {
        return List.of(RESPONSE_BYTES_10M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        return new double[] {context.identity().sum(RESPONSE_BYTES, incoming.timestamp())};
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        context.identity().add(RESPONSE_BYTES, completed.timestamp(), completed.responseBytes());
    }
}
