// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FlaggedEventPublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
    private static final RequestEvent INCOMING =
            RequestEvent.incoming(NOW, "user:alice", "198.51.100.4", "GET /accounts/{id}", "1001", 0);

    private final List<Object> published = new ArrayList<>();
    private final FlaggedEventPublisher listener = new FlaggedEventPublisher(published::add);

    @Test
    void publishesFlaggedRequests() {
        ThreatAssessment flagged = new ThreatAssessment(0.9, new Verdict.Flag("guard rule request-flood"), Mode.SHADOW, List.of());

        listener.onAssessment(INCOMING, flagged);

        IsolaFlaggedEvent event = (IsolaFlaggedEvent) published.getFirst();
        assertEquals(new IsolaFlaggedEvent(NOW, "GET /accounts/{id}", flagged), event);
        assertEquals("guard rule request-flood", event.reason());
    }

    @Test
    void ignoresAllowedRequests() {
        listener.onAssessment(INCOMING, new ThreatAssessment(0.1, new Verdict.Allow(), Mode.SHADOW, List.of()));

        assertTrue(published.isEmpty());
    }
}
