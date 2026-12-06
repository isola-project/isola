// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RequestEventTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final String IDENTITY = "user-42";
    private static final String GROUP = "GET /accounts/{id}";
    private static final String OBJECT_ID = "1001";
    private static final long REQUEST_BYTES = 120L;
    private static final int OK = 200;
    private static final long RESPONSE_BYTES = 2_048L;
    private static final Duration LATENCY = Duration.ofMillis(12);

    @Test
    void incomingEventHasNoResponseDetails() {
        RequestEvent event = RequestEvent.incoming(NOW, IDENTITY, GROUP, OBJECT_ID, REQUEST_BYTES);

        assertFalse(event.isCompleted());
        assertEquals(RequestEvent.STATUS_UNKNOWN, event.status());
        assertEquals(0L, event.responseBytes());
        assertEquals(Duration.ZERO, event.latency());
    }

    @Test
    void completedEventKeepsTheRequestAndAddsTheResponse() {
        RequestEvent completed = RequestEvent.incoming(NOW, IDENTITY, GROUP, OBJECT_ID, REQUEST_BYTES)
                .completed(OK, RESPONSE_BYTES, LATENCY);

        assertTrue(completed.isCompleted());
        assertEquals(IDENTITY, completed.identity());
        assertEquals(OBJECT_ID, completed.objectId());
        assertEquals(OK, completed.status());
        assertEquals(RESPONSE_BYTES, completed.responseBytes());
        assertEquals(LATENCY, completed.latency());
    }

    @Test
    void objectIdIsOptional() {
        assertNull(RequestEvent.incoming(NOW, IDENTITY, GROUP, null, REQUEST_BYTES).objectId());
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class,
                () -> RequestEvent.incoming(NOW, " ", GROUP, null, REQUEST_BYTES));
        assertThrows(IllegalArgumentException.class,
                () -> RequestEvent.incoming(NOW, IDENTITY, GROUP, "", REQUEST_BYTES));
        assertThrows(IllegalArgumentException.class,
                () -> RequestEvent.incoming(NOW, IDENTITY, GROUP, null, -1L));
        assertThrows(IllegalArgumentException.class,
                () -> RequestEvent.incoming(NOW, IDENTITY, GROUP, null, REQUEST_BYTES)
                        .completed(OK, RESPONSE_BYTES, Duration.ofMillis(-1)));
    }
}
