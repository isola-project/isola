// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.LoginAttempt;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.EndpointStats;
import io.github.isolaproject.core.window.IdentityWindow;
import java.time.Duration;
import java.time.Instant;

/** Builders for the events and contexts the extractor tests share. */
final class Events {

    static final Instant START = Instant.parse("2026-12-06T10:00:00Z");
    static final String IDENTITY = "user-42";
    static final String CLIENT_IP = "203.0.113.7";
    static final String ACCOUNTS = "GET /accounts/{id}";
    static final String ORDERS = "GET /orders/{id}";
    static final String LOGIN = "POST /login";
    static final int OK = 200;
    static final int UNAUTHORIZED = 401;
    static final long REQUEST_BYTES = 100L;
    static final long RESPONSE_BYTES = 1_000L;
    static final Duration LATENCY = Duration.ofMillis(5);

    private Events() {
    }

    /** A context whose identity and client IP windows are different. */
    static FeatureContext context() {
        return new FeatureContext(new IdentityWindow(START), new IdentityWindow(START), new EndpointStats());
    }

    /** A context for a caller identified by IP only: one window serves as both. */
    static FeatureContext ipOnlyContext() {
        IdentityWindow window = new IdentityWindow(START);
        return new FeatureContext(window, window, new EndpointStats());
    }

    static RequestEvent incoming(Instant at, String group, String objectId) {
        return RequestEvent.incoming(at, IDENTITY, CLIENT_IP, group, objectId, REQUEST_BYTES);
    }

    static RequestEvent completed(Instant at, String group, String objectId, int status) {
        return incoming(at, group, objectId).completed(status, RESPONSE_BYTES, LATENCY);
    }

    static RequestEvent login(Instant at, String username, LoginAttempt.Outcome outcome) {
        return RequestEvent.incoming(at, CLIENT_IP, CLIENT_IP, LOGIN, null, REQUEST_BYTES)
                .withLogin(new LoginAttempt(username, outcome))
                .completed(outcome == LoginAttempt.Outcome.FAILED ? UNAUTHORIZED : OK, RESPONSE_BYTES, LATENCY);
    }
}
