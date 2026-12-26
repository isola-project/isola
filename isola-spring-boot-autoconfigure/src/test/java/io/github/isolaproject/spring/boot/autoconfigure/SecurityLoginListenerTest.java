// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.isolaproject.core.LoginAttempt;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authentication.event.AbstractAuthenticationEvent;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;

class SecurityLoginListenerTest {

    private final SecurityLoginListener listener = new SecurityLoginListener();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private static TestingAuthenticationToken token(String name) {
        return new TestingAuthenticationToken(name, "password");
    }

    private void publishDuringRequest(AbstractAuthenticationEvent event) {
        ScopedValue.where(LoginCaptureFilter.CURRENT_REQUEST, request).run(() -> listener.onApplicationEvent(event));
    }

    @Test
    void recordsSuccessesAndFailures() {
        publishDuringRequest(new AuthenticationSuccessEvent(token("alice")));
        assertEquals(new LoginAttempt("alice", LoginAttempt.Outcome.SUCCEEDED), LoginAttempts.take(request));

        publishDuringRequest(new AuthenticationFailureBadCredentialsEvent(token("bob"), new BadCredentialsException("bad")));
        assertEquals(new LoginAttempt("bob", LoginAttempt.Outcome.FAILED), LoginAttempts.take(request));
    }

    @Test
    void doesNotCountTheInteractiveSuccessEventAgain() {
        publishDuringRequest(new InteractiveAuthenticationSuccessEvent(token("alice"), getClass()));

        assertNull(LoginAttempts.take(request));
    }

    @Test
    void ignoresBlankUsernames() {
        publishDuringRequest(new AuthenticationSuccessEvent(token(" ")));

        assertNull(LoginAttempts.take(request));
    }

    @Test
    void ignoresEventsOutsideARequest() {
        listener.onApplicationEvent(new AuthenticationSuccessEvent(token("alice")));

        assertNull(LoginAttempts.take(request));
    }
}
