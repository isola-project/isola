// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import java.util.Objects;

/**
 * A request to a login endpoint. Transport adapters attach it to the {@link RequestEvent} of
 * configured login endpoint groups; the outcome is known only after the response.
 *
 * @param username the username tried; only ever stored inside sketches, never as text
 * @param outcome  {@link Outcome#PENDING} before the response, then success or failure
 */
public record LoginAttempt(String username, Outcome outcome) {

    public LoginAttempt {
        Objects.requireNonNull(username, "username");
        if (username.isBlank()) {
            throw new IllegalArgumentException("username must not be blank");
        }
        Objects.requireNonNull(outcome, "outcome");
    }

    /**
     * A login attempt whose outcome is not known yet.
     *
     * @param username the username tried
     * @return a pending attempt
     */
    public static LoginAttempt pending(String username) {
        return new LoginAttempt(username, Outcome.PENDING);
    }

    /**
     * Returns this attempt with its outcome.
     *
     * @param result the outcome
     * @return a new attempt
     */
    public LoginAttempt withOutcome(Outcome result) {
        return new LoginAttempt(username, result);
    }

    /**
     * Whether the attempt is known to have failed.
     *
     * @return {@code true} for {@link Outcome#FAILED}
     */
    public boolean failed() {
        return outcome == Outcome.FAILED;
    }

    /** Result of a login attempt. */
    public enum Outcome {

        /** The response has not been produced yet. */
        PENDING,

        /** Credentials were accepted. */
        SUCCEEDED,

        /** Credentials were rejected. */
        FAILED
    }
}
