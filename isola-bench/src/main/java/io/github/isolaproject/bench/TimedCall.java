// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.time.Instant;
import java.util.Objects;

/**
 * A call and the simulated time at which it is sent.
 *
 * @param at   simulated send time
 * @param call the request
 */
public record TimedCall(Instant at, HttpCall call) {

    public TimedCall {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(call, "call");
    }
}
