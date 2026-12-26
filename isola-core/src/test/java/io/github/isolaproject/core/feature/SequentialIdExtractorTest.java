// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.FeatureContext;
import org.junit.jupiter.api.Test;

class SequentialIdExtractorTest {

    private static final int STEPS = 100;
    private static final int FIRST_ID = 1_000;
    private static final double EXACT = 1e-12;

    private final SequentialIdExtractor extractor = new SequentialIdExtractor();

    @Test
    void walkingIdsOneByOneGivesARatioNearOne() {
        FeatureContext context = Events.context();
        for (int i = 0; i < STEPS; i++) {
            observe(context, i, Integer.toString(FIRST_ID + i));
        }

        // Every ID but the first follows its predecessor.
        assertEquals((STEPS - 1) / (double) STEPS, value(context, STEPS), EXACT);
    }

    @Test
    void scatteredIdsGiveZero() {
        FeatureContext context = Events.context();
        observe(context, 0, "1001");
        observe(context, 1, "4500");
        observe(context, 2, "1001");
        observe(context, 3, "9312");

        assertEquals(0.0, value(context, 4), EXACT);
    }

    @Test
    void nonNumericIdsAreIgnored() {
        FeatureContext context = Events.context();
        observe(context, 0, "1001");
        observe(context, 1, "c0ffee");
        observe(context, 2, "1002");

        assertEquals(0.5, value(context, 3), EXACT);
        assertEquals(0.0, value(Events.context(), 0), EXACT);
    }

    @Test
    void numericCheckAcceptsOnlyPlainDigitsThatFitALong() {
        assertTrue(SequentialIdExtractor.isNumeric("0042"));
        assertTrue(SequentialIdExtractor.isNumeric("999999999999999999"));
        assertFalse(SequentialIdExtractor.isNumeric("9999999999999999999"));
        assertFalse(SequentialIdExtractor.isNumeric("-1"));
        assertFalse(SequentialIdExtractor.isNumeric("12a"));
    }

    private void observe(FeatureContext context, int second, String objectId) {
        extractor.observe(Events.completed(START.plusSeconds(second), ACCOUNTS, objectId, OK), context);
    }

    private double value(FeatureContext context, int second) {
        return extractor.extract(Events.incoming(START.plusSeconds(second), ACCOUNTS, null), context)[0];
    }
}
