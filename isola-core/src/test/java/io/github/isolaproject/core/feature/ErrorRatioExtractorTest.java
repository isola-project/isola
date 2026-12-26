// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.isolaproject.core.FeatureContext;
import org.junit.jupiter.api.Test;

class ErrorRatioExtractorTest {

    private static final int[] STATUSES = {200, 401, 403, 404, 500, 201, 302, 404};
    private static final double DENIED_OR_MISSING_SHARE = 4.0 / 8.0;
    private static final double EXACT = 1e-12;

    private final ErrorRatioExtractor extractor = new ErrorRatioExtractor();

    @Test
    void countsOnly401403And404() {
        FeatureContext context = Events.context();
        for (int i = 0; i < STATUSES.length; i++) {
            extractor.observe(Events.completed(START.plusSeconds(i), ACCOUNTS, null, STATUSES[i]), context);
        }

        assertEquals(DENIED_OR_MISSING_SHARE, value(context, STATUSES.length), EXACT);
    }

    @Test
    void noHistoryGivesZero() {
        assertEquals(0.0, value(Events.context(), 0), EXACT);
    }

    private double value(FeatureContext context, int second) {
        return extractor.extract(Events.incoming(START.plusSeconds(second), ACCOUNTS, null), context)[0];
    }
}
