// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.RESPONSE_BYTES;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.isolaproject.core.FeatureContext;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class ResponseBytesExtractorTest {

    private static final int REQUESTS = 4;

    private final ResponseBytesExtractor extractor = new ResponseBytesExtractor();

    @Test
    void sumsResponseBytesOverTenMinutes() {
        FeatureContext context = Events.context();
        for (int i = 0; i < REQUESTS; i++) {
            extractor.observe(Events.completed(START.plusSeconds(i), ACCOUNTS, null, OK), context);
        }

        assertEquals(REQUESTS * RESPONSE_BYTES, value(context, Duration.ofSeconds(REQUESTS)));
        assertEquals(0.0, value(context, Duration.ofMinutes(11)));
    }

    private double value(FeatureContext context, Duration after) {
        return extractor.extract(Events.incoming(START.plus(after), ACCOUNTS, null), context)[0];
    }
}
