// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.isolaproject.core.LoginAttempt;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class LoginAttemptsTest {

    @Test
    void takeReturnsTheLastAttemptOnce() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoginAttempts.record(request, new LoginAttempt("alice", LoginAttempt.Outcome.FAILED));
        LoginAttempts.record(request, new LoginAttempt("alice", LoginAttempt.Outcome.SUCCEEDED));

        assertEquals(new LoginAttempt("alice", LoginAttempt.Outcome.SUCCEEDED), LoginAttempts.take(request));
        assertNull(LoginAttempts.take(request));
    }

    @Test
    void ignoresUnrelatedAttributeValues() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(LoginAttempts.ATTRIBUTE, "not an attempt");

        assertNull(LoginAttempts.take(request));
    }
}
