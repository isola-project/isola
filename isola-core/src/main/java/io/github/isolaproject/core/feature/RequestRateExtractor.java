// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.CounterSpec;
import java.util.List;

/** Requests per identity over 1 and 10 minutes. Targets resource abuse and scraping. */
public final class RequestRateExtractor implements FeatureExtractor {

    /** Requests in the last minute. */
    public static final String REQUESTS_1M = "requests.1m";

    /** Requests in the last 10 minutes. */
    public static final String REQUESTS_10M = "requests.10m";

    private static final CounterSpec ONE_MINUTE =
            new CounterSpec(REQUESTS_1M, Windows.ONE_MINUTE, Windows.COUNTER_BUCKETS);
    private static final CounterSpec TEN_MINUTES = Windows.tenMinuteCounter(REQUESTS_10M);

    @Override
    public List<String> featureNames() {
        return List.of(REQUESTS_1M, REQUESTS_10M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        return new double[] {
            context.identity().sum(ONE_MINUTE, incoming.timestamp()),
            context.identity().sum(TEN_MINUTES, incoming.timestamp())
        };
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        context.identity().add(ONE_MINUTE, completed.timestamp(), 1L);
        context.identity().add(TEN_MINUTES, completed.timestamp(), 1L);
    }
}
