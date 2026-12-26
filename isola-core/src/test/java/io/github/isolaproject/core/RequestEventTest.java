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
    private static final String CLIENT_IP = "203.0.113.7";
    private static final String GROUP = "GET /accounts/{id}";
    private static final String LOGIN_GROUP = "POST /login";
    private static final String OBJECT_ID = "1001";
    private static final String USERNAME = "alice";
    private static final long REQUEST_BYTES = 120L;
    private static final int OK = 200;
    private static final int UNAUTHORIZED = 401;
    private static final long RESPONSE_BYTES = 2_048L;
    private static final Duration LATENCY = Duration.ofMillis(12);

    @Test
    void incomingEventHasNoResponseDetails() {
        RequestEvent event = incoming(OBJECT_ID);

        assertFalse(event.isCompleted());
        assertEquals(CLIENT_IP, event.clientIp());
        assertNull(event.login());
        assertEquals(RequestEvent.STATUS_UNKNOWN, event.status());
        assertEquals(0L, event.responseBytes());
        assertEquals(Duration.ZERO, event.latency());
    }

    @Test
    void completedEventKeepsTheRequestAndAddsTheResponse() {
        RequestEvent completed = incoming(OBJECT_ID).completed(OK, RESPONSE_BYTES, LATENCY);

        assertTrue(completed.isCompleted());
        assertEquals(IDENTITY, completed.identity());
        assertEquals(CLIENT_IP, completed.clientIp());
        assertEquals(OBJECT_ID, completed.objectId());
        assertEquals(OK, completed.status());
        assertEquals(RESPONSE_BYTES, completed.responseBytes());
        assertEquals(LATENCY, completed.latency());
    }

    @Test
    void loginAttemptIsKeptThroughCompletionAndGetsItsOutcome() {
        RequestEvent incoming = RequestEvent.incoming(NOW, CLIENT_IP, CLIENT_IP, LOGIN_GROUP, null, REQUEST_BYTES)
                .withLogin(LoginAttempt.pending(USERNAME));
        RequestEvent completed = incoming.completed(UNAUTHORIZED, RESPONSE_BYTES, LATENCY);
        RequestEvent failed = completed.withLogin(completed.login().withOutcome(LoginAttempt.Outcome.FAILED));

        assertEquals(LoginAttempt.Outcome.PENDING, completed.login().outcome());
        assertFalse(completed.login().failed());
        assertEquals(USERNAME, failed.login().username());
        assertTrue(failed.login().failed());
        assertEquals(UNAUTHORIZED, failed.status());
    }

    @Test
    void objectIdIsOptional() {
        assertNull(incoming(null).objectId());
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class,
                () -> RequestEvent.incoming(NOW, " ", CLIENT_IP, GROUP, null, REQUEST_BYTES));
        assertThrows(IllegalArgumentException.class,
                () -> RequestEvent.incoming(NOW, IDENTITY, "", GROUP, null, REQUEST_BYTES));
        assertThrows(IllegalArgumentException.class, () -> incoming(""));
        assertThrows(IllegalArgumentException.class,
                () -> RequestEvent.incoming(NOW, IDENTITY, CLIENT_IP, GROUP, null, -1L));
        assertThrows(IllegalArgumentException.class,
                () -> incoming(null).completed(OK, RESPONSE_BYTES, Duration.ofMillis(-1)));
        assertThrows(IllegalArgumentException.class, () -> LoginAttempt.pending(" "));
    }

    private static RequestEvent incoming(String objectId) {
        return RequestEvent.incoming(NOW, IDENTITY, CLIENT_IP, GROUP, objectId, REQUEST_BYTES);
    }
}
