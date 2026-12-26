// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.ORDERS;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.FeatureContext;
import org.junit.jupiter.api.Test;

class DistinctObjectIdsExtractorTest {

    private static final int NORMAL_VISITS = 30;
    private static final int ENUMERATED_IDS = 200;
    private static final int FIRST_ID = 1_000;
    private static final int OWN_ACCOUNTS = 3;
    private static final double ENUMERATION_FLOOR = 150.0;

    private final DistinctObjectIdsExtractor extractor = new DistinctObjectIdsExtractor();

    @Test
    void normalUseRevisitsAFewObjects() {
        FeatureContext context = Events.context();
        for (int i = 0; i < NORMAL_VISITS; i++) {
            observe(context, i, ACCOUNTS, Integer.toString(FIRST_ID + i % OWN_ACCOUNTS));
        }

        assertEquals(OWN_ACCOUNTS, value(context, NORMAL_VISITS, ACCOUNTS));
    }

    @Test
    void enumerationTouchesManyObjects() {
        FeatureContext context = Events.context();
        for (int i = 0; i < ENUMERATED_IDS; i++) {
            observe(context, i, ACCOUNTS, Integer.toString(FIRST_ID + i));
        }

        double value = value(context, ENUMERATED_IDS, ACCOUNTS);
        assertTrue(value > ENUMERATION_FLOOR, "distinct IDs " + value);
    }

    @Test
    void countsArePerEndpointGroupAndSkipRequestsWithoutIds() {
        FeatureContext context = Events.context();
        observe(context, 0, ACCOUNTS, "1");
        observe(context, 1, ACCOUNTS, null);
        observe(context, 2, ORDERS, "2");
        observe(context, 3, ORDERS, "3");

        assertEquals(1.0, value(context, 4, ACCOUNTS));
        assertEquals(2.0, value(context, 4, ORDERS));
    }

    private void observe(FeatureContext context, int second, String group, String objectId) {
        extractor.observe(Events.completed(START.plusSeconds(second), group, objectId, OK), context);
    }

    private double value(FeatureContext context, int second, String group) {
        return extractor.extract(Events.incoming(START.plusSeconds(second), group, null), context)[0];
    }
}
