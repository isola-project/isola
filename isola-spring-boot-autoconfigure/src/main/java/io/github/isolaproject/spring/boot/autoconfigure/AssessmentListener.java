// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;

/**
 * Called after every assessment, on the request thread and before the handler runs. Declare beans
 * of this type to receive assessments; they are called in {@code @Order} order. A listener that
 * throws is logged and skipped; it never fails the request.
 */
@FunctionalInterface
public interface AssessmentListener {

    /**
     * Receives one assessment. Must be fast: it adds to every request's latency.
     *
     * @param incoming   the assessed request; its identity and client IP are raw values, so do
     *                   not store or log them
     * @param assessment the assessment
     */
    void onAssessment(RequestEvent incoming, ThreatAssessment assessment);
}
