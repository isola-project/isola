// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * One labeled session: the unit in which detection and false positives are measured. Calls are in
 * time order; a session keeps one cookie jar.
 *
 * @param id    unique ID
 * @param kind  what the session is
 * @param calls the requests, in time order
 */
public record Session(int id, SessionKind kind, List<TimedCall> calls) {

    public Session {
        Objects.requireNonNull(kind, "kind");
        calls = List.copyOf(calls);
        if (calls.isEmpty()) {
            throw new IllegalArgumentException("a session needs at least one call");
        }
        for (int i = 1; i < calls.size(); i++) {
            if (calls.get(i).at().isBefore(calls.get(i - 1).at())) {
                throw new IllegalArgumentException("calls must be in time order");
            }
        }
    }

    /**
     * When the session starts.
     *
     * @return the time of the first call
     */
    public Instant start() {
        return calls.getFirst().at();
    }
}
