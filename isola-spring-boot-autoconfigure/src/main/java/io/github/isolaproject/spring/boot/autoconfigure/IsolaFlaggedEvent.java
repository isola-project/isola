// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import java.time.Instant;
import java.util.Objects;

/**
 * Published as a Spring application event when a request is flagged. Receive it with
 * {@code @EventListener}. Listeners run on the request thread before the handler unless they are
 * {@code @Async}.
 *
 * <p>It carries no identity, IP or object ID; read {@code IsolaEngine.CURRENT} in the handler if
 * the application needs to act on the caller.
 *
 * @param timestamp     when the request arrived
 * @param endpointGroup the request's endpoint group
 * @param assessment    the assessment, with a {@link Verdict.Flag} verdict
 */
public record IsolaFlaggedEvent(Instant timestamp, String endpointGroup, ThreatAssessment assessment) {

    public IsolaFlaggedEvent {
        Objects.requireNonNull(timestamp, "timestamp");
        Objects.requireNonNull(endpointGroup, "endpointGroup");
        Objects.requireNonNull(assessment, "assessment");
    }

    /**
     * The flag reason.
     *
     * @return the reason of the {@link Verdict.Flag} verdict
     */
    public String reason() {
        return assessment.verdict() instanceof Verdict.Flag(String reason) ? reason : "";
    }
}
