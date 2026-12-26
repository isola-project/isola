// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ModelThresholdTest {

    private static final Instant TRAINED_AT = Instant.parse("2026-12-06T10:00:00Z");
    private static final double THRESHOLD = 0.62;

    @Test
    void scoresTiedWithTheThresholdAreNotFlagged() {
        EndpointGroupState.Model model = new EndpointGroupState.Model(null, null, THRESHOLD, TRAINED_AT);

        assertFalse(model.flags(THRESHOLD), "very regular traffic ties with the calibrated quantile");
        assertTrue(model.flags(Math.nextUp(THRESHOLD)));
        assertFalse(model.flags(THRESHOLD - 0.1));
    }

    @Test
    void uncalibratedModelNeverFlags() {
        EndpointGroupState.Model model = new EndpointGroupState.Model(null, null, Double.NaN, TRAINED_AT);

        assertFalse(model.flags(1.0));
    }
}
