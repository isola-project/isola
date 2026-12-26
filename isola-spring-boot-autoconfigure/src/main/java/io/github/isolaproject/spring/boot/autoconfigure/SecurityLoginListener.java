// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.LoginAttempt;
import org.springframework.context.ApplicationListener;
import org.springframework.security.authentication.event.AbstractAuthenticationEvent;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.core.Authentication;

/**
 * Turns Spring Security's authentication events into login attempts on the current request, so
 * the failed-login and distinct-username features work without reading request bodies.
 *
 * <p>Only {@link AuthenticationSuccessEvent} and {@link AbstractAuthenticationFailureEvent} count;
 * the interactive success event that follows a form login is not counted again. Events published
 * outside a request handled by {@link LoginCaptureFilter} are ignored.
 */
public final class SecurityLoginListener implements ApplicationListener<AbstractAuthenticationEvent> {

    @Override
    public void onApplicationEvent(AbstractAuthenticationEvent event) {
        if (!LoginCaptureFilter.CURRENT_REQUEST.isBound()) {
            return;
        }
        LoginAttempt.Outcome outcome = switch (event) {
            case AuthenticationSuccessEvent success -> LoginAttempt.Outcome.SUCCEEDED;
            case AbstractAuthenticationFailureEvent failure -> LoginAttempt.Outcome.FAILED;
            default -> null;
        };
        String username = username(event.getAuthentication());
        if (outcome != null && username != null) {
            LoginAttempts.record(LoginCaptureFilter.CURRENT_REQUEST.get(), new LoginAttempt(username, outcome));
        }
    }

    private static String username(Authentication authentication) {
        String name = authentication == null ? null : authentication.getName();
        return name == null || name.isBlank() ? null : name;
    }
}
