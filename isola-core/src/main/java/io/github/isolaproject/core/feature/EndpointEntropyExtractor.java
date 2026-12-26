// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.CounterSpec;
import java.util.List;

/**
 * Shannon entropy, in bits, of how the identity's requests over 10 minutes spread across endpoint
 * groups. A scraper hammering one listing scores near 0; a scanner touching every route scores
 * high. Targets scraping and scanners.
 */
public final class EndpointEntropyExtractor implements FeatureExtractor {

    /** Entropy of the endpoint-group distribution in the last 10 minutes. */
    public static final String ENDPOINT_ENTROPY_10M = "endpointEntropy.10m";

    private static final CounterSpec REQUESTS_PER_GROUP = Windows.tenMinuteCounter("requestsPerGroup.10m");

    @Override
    public List<String> featureNames() {
        return List.of(ENDPOINT_ENTROPY_10M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        return new double[] {entropyBits(context.identity().scopedSums(REQUESTS_PER_GROUP, incoming.timestamp()))};
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        context.identity().addScoped(REQUESTS_PER_GROUP, completed.endpointGroup(), completed.timestamp(), 1L);
    }

    static double entropyBits(long[] counts) {
        long total = 0L;
        for (long count : counts) {
            total += count;
        }
        if (total == 0L) {
            return 0.0;
        }
        double entropy = 0.0;
        for (long count : counts) {
            if (count > 0L) {
                double share = (double) count / total;
                entropy -= share * Math.log(share);
            }
        }
        // Clamp the tiny negative rounding a single group can produce.
        return Math.max(0.0, entropy / Math.log(2.0));
    }
}
