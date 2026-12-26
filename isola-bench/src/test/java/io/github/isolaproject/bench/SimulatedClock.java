// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.time.Instant;
import java.time.InstantSource;
import java.util.Objects;

/** A clock the simulation sets before each call. */
final class SimulatedClock implements InstantSource {

    private volatile Instant now;

    SimulatedClock(Instant start) {
        this.now = Objects.requireNonNull(start, "start");
    }

    void set(Instant instant) {
        now = Objects.requireNonNull(instant, "instant");
    }

    @Override
    public Instant instant() {
        return now;
    }
}
