// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import io.github.isolaproject.core.FeatureContext;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RequestRateExtractorTest {

    private static final int REQUESTS = 5;

    private final RequestRateExtractor extractor = new RequestRateExtractor();

    @Test
    void countsPastRequestsButNotTheCurrentOne() {
        FeatureContext context = Events.context();
        for (int i = 0; i < REQUESTS; i++) {
            extractor.observe(Events.completed(START.plusSeconds(i), ACCOUNTS, null, OK), context);
        }

        double[] values = extractor.extract(Events.incoming(START.plusSeconds(REQUESTS), ACCOUNTS, null), context);

        assertArrayEquals(new double[] {REQUESTS, REQUESTS}, values);
    }

    @Test
    void oneMinuteWindowEmptiesBeforeTheTenMinuteWindow() {
        FeatureContext context = Events.context();
        extractor.observe(Events.completed(START, ACCOUNTS, null, OK), context);
        Instant fiveMinutesLater = START.plus(Duration.ofMinutes(5));

        assertArrayEquals(new double[] {0, 1},
                extractor.extract(Events.incoming(fiveMinutesLater, ACCOUNTS, null), context));
    }
}
