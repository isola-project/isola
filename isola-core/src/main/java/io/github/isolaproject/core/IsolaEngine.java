// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

/**
 * Assesses requests against learned behavior. Transport adapters call {@link #assess} before the
 * handler and {@link #observe} after the response, and bind {@link #CURRENT} around the handler so
 * application code can read the assessment.
 *
 * <p>Implementations are thread-safe and fail open: an internal error allows the request rather
 * than failing it.
 */
public interface IsolaEngine {

    /** The assessment of the request being handled, bound by the transport adapter. */
    ScopedValue<ThreatAssessment> CURRENT = ScopedValue.newInstance();

    /**
     * Assesses an incoming request from the caller's history.
     *
     * @param incoming the request, before the handler runs
     * @return the assessment; never {@code null}
     */
    ThreatAssessment assess(RequestEvent incoming);

    /**
     * Records a completed request, so it feeds the next assessments.
     *
     * @param completed the request with response details
     */
    void observe(RequestEvent completed);
}
