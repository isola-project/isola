// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.isolaproject.core.FeatureContext;
import org.junit.jupiter.api.Test;

class EndpointEntropyExtractorTest {

    private static final int GROUPS = 8;
    private static final int REQUESTS_PER_GROUP = 3;
    private static final double THREE_BITS = 3.0;
    private static final double EXACT = 1e-12;

    private final EndpointEntropyExtractor extractor = new EndpointEntropyExtractor();

    @Test
    void oneGroupHasZeroEntropy() {
        FeatureContext context = Events.context();
        for (int i = 0; i < REQUESTS_PER_GROUP; i++) {
            extractor.observe(Events.completed(START.plusSeconds(i), ACCOUNTS, null, OK), context);
        }

        assertEquals(0.0, value(context), EXACT);
    }

    @Test
    void evenSpreadOverEightGroupsIsThreeBits() {
        FeatureContext context = Events.context();
        for (int g = 0; g < GROUPS; g++) {
            for (int i = 0; i < REQUESTS_PER_GROUP; i++) {
                extractor.observe(Events.completed(START.plusSeconds(i), "GET /route-" + g, null, OK), context);
            }
        }

        assertEquals(THREE_BITS, value(context), EXACT);
    }

    @Test
    void entropyOfKnownDistributions() {
        assertEquals(0.0, EndpointEntropyExtractor.entropyBits(new long[0]), EXACT);
        assertEquals(0.0, EndpointEntropyExtractor.entropyBits(new long[] {0L, 0L}), EXACT);
        assertEquals(1.0, EndpointEntropyExtractor.entropyBits(new long[] {5L, 5L, 0L}), EXACT);
        assertEquals(1.5, EndpointEntropyExtractor.entropyBits(new long[] {2L, 1L, 1L}), EXACT);
    }

    private double value(FeatureContext context) {
        return extractor.extract(Events.incoming(START.plusSeconds(REQUESTS_PER_GROUP), ACCOUNTS, null), context)[0];
    }
}
