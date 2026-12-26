// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import io.github.isolaproject.core.Mode;
import java.time.Instant;

/**
 * Readiness of one endpoint group, for operators deciding when to trust or enforce it.
 *
 * @param endpointGroup  the endpoint group
 * @param mode           current mode
 * @param samples        requests recorded for training since the group was created
 * @param learningSince  when the group was first seen
 * @param modelTrainedAt when the current model was trained, or {@code null} while learning
 * @param flagThreshold  model score at which requests are flagged, or {@link Double#NaN} before
 *                       the first calibration completes
 */
public record GroupStatus(
        String endpointGroup,
        Mode mode,
        long samples,
        Instant learningSince,
        Instant modelTrainedAt,
        double flagThreshold) {

    /**
     * Whether the model flags requests yet.
     *
     * @return {@code true} once a threshold is calibrated
     */
    public boolean calibrated() {
        return !Double.isNaN(flagThreshold);
    }
}
