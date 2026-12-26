// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.CLIENT_IP;
import static io.github.isolaproject.core.feature.Events.IDENTITY;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.REQUEST_BYTES;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.RequestEvent;
import org.junit.jupiter.api.Test;

class RequestSizeExtractorTest {

    private static final int BASELINE_REQUESTS = 50;
    private static final long OVERSIZED_BYTES = 100_000L;
    private static final double EXACT = 1e-12;

    private final RequestSizeExtractor extractor = new RequestSizeExtractor();

    @Test
    void noBaselineGivesTheNeutralRatio() {
        assertEquals(RequestSizeExtractor.NEUTRAL_RATIO, ratio(Events.context(), OVERSIZED_BYTES), EXACT);
    }

    @Test
    void comparesTheCurrentRequestWithTheEndpointMedian() {
        FeatureContext context = Events.context();
        for (int i = 0; i < BASELINE_REQUESTS; i++) {
            extractor.observe(Events.completed(START.plusSeconds(i), ACCOUNTS, null, OK), context);
        }

        assertEquals(1.0, ratio(context, REQUEST_BYTES), EXACT);
        assertEquals((OVERSIZED_BYTES + 1.0) / (REQUEST_BYTES + 1.0), ratio(context, OVERSIZED_BYTES), EXACT);
        assertEquals(1.0 / (REQUEST_BYTES + 1.0), ratio(context, 0L), EXACT);
    }

    private double ratio(FeatureContext context, long requestBytes) {
        RequestEvent incoming = RequestEvent.incoming(START, IDENTITY, CLIENT_IP, ACCOUNTS, null, requestBytes);
        return extractor.extract(incoming, context)[0];
    }
}
