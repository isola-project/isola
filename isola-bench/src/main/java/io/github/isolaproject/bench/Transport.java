// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.time.Instant;

/** Sends simulated calls to the application under test. */
public interface Transport {

    /**
     * Sends one call at a simulated time. Calls arrive in non-decreasing time order.
     *
     * @param session the session the call belongs to (its cookies are the transport's business)
     * @param at      simulated time of the call
     * @param call    the request
     * @return the response status and whether Isola flagged it
     */
    CallResult send(Session session, Instant at, HttpCall call);
}
