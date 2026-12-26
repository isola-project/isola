// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;

/** Publishes an {@link IsolaFlaggedEvent} for every flagged request. */
public final class FlaggedEventPublisher implements AssessmentListener {

    private final ApplicationEventPublisher publisher;

    /**
     * Creates the listener.
     *
     * @param publisher where events go
     */
    public FlaggedEventPublisher(ApplicationEventPublisher publisher) {
        this.publisher = Objects.requireNonNull(publisher, "publisher");
    }

    @Override
    public void onAssessment(RequestEvent incoming, ThreatAssessment assessment) {
        if (assessment.verdict() instanceof Verdict.Flag) {
            publisher.publishEvent(new IsolaFlaggedEvent(incoming.timestamp(), incoming.endpointGroup(), assessment));
        }
    }
}
