// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.FeatureContext;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class InterArrivalExtractorTest {

    private static final int REQUESTS = 20;
    private static final long SCRIPT_INTERVAL_MILLIS = 500L;
    private static final long[] HUMAN_OFFSETS_MILLIS = {0, 300, 4_100, 4_600, 12_000, 12_200, 30_000, 31_500};
    private static final double HUMAN_FLOOR = 0.8;
    private static final double EXACT = 1e-12;

    private final InterArrivalExtractor extractor = new InterArrivalExtractor();

    @Test
    void scriptedClientHasNearZeroVariation() {
        FeatureContext context = Events.context();
        Instant at = START;
        for (int i = 0; i < REQUESTS; i++) {
            at = START.plusMillis(i * SCRIPT_INTERVAL_MILLIS);
            observe(context, at);
        }

        assertEquals(0.0, value(context, at.plusMillis(SCRIPT_INTERVAL_MILLIS)), EXACT);
    }

    @Test
    void burstyHumanHasHighVariation() {
        FeatureContext context = Events.context();
        for (long offset : HUMAN_OFFSETS_MILLIS) {
            observe(context, START.plusMillis(offset));
        }

        double value = value(context, START.plusMillis(HUMAN_OFFSETS_MILLIS[HUMAN_OFFSETS_MILLIS.length - 1]));
        assertTrue(value > HUMAN_FLOOR, "coefficient of variation " + value);
    }

    @Test
    void tooFewRequestsReportTheNeutralValue() {
        FeatureContext context = Events.context();
        observe(context, START);

        assertEquals(InterArrivalExtractor.NEUTRAL_CV, value(context, START.plusSeconds(1)), EXACT);
    }

    private void observe(FeatureContext context, Instant at) {
        extractor.observe(Events.completed(at, ACCOUNTS, null, OK), context);
    }

    private double value(FeatureContext context, Instant at) {
        return extractor.extract(Events.incoming(at, ACCOUNTS, null), context)[0];
    }
}
