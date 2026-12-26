// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.util.Objects;

/**
 * How Isola treated one session.
 *
 * @param session        the session
 * @param firstFlag      index of the first flagged call, or -1 if none was flagged
 * @param firstReason    reason of the first flag, or {@code null}
 * @param flaggedCalls   number of flagged calls
 */
public record SessionOutcome(Session session, int firstFlag, String firstReason, int flaggedCalls) {

    public SessionOutcome {
        Objects.requireNonNull(session, "session");
    }

    /**
     * Whether any call of the session was flagged.
     *
     * @return {@code true} if flagged
     */
    public boolean flagged() {
        return firstFlag >= 0;
    }
}
