// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.LoginAttempt;
import jakarta.servlet.ServletRequest;
import java.util.Objects;

/**
 * Carries the login attempt made during a request (for example reported by Spring Security's
 * authentication events) to the filter that observes the request. The last attempt of a request
 * wins.
 */
public final class LoginAttempts {

    /** Request attribute holding the {@link LoginAttempt}. */
    public static final String ATTRIBUTE = LoginAttempts.class.getName() + ".attempt";

    private LoginAttempts() {
    }

    /**
     * Records a login attempt on a request.
     *
     * @param request the request that attempted to log in
     * @param attempt the attempt, with its outcome
     */
    public static void record(ServletRequest request, LoginAttempt attempt) {
        request.setAttribute(ATTRIBUTE, Objects.requireNonNull(attempt, "attempt"));
    }

    /**
     * Removes and returns the login attempt of a request, so it is observed only once.
     *
     * @param request the request
     * @return the attempt, or {@code null} when the request made none
     */
    public static LoginAttempt take(ServletRequest request) {
        if (request.getAttribute(ATTRIBUTE) instanceof LoginAttempt attempt) {
            request.removeAttribute(ATTRIBUTE);
            return attempt;
        }
        return null;
    }
}
