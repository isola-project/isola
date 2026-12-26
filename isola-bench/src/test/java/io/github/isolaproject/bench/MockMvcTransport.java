// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Sends calls through MockMvc, so they pass the demo's whole filter chain (Isola's capture
 * filter, Spring Security, Isola's filter) and handlers. Keeps one HTTP session per simulated
 * session.
 */
final class MockMvcTransport implements Transport {

    private final MockMvc mvc;
    private final SimulatedClock clock;
    private final LastAssessment assessments;
    private final Map<Integer, MockHttpSession> httpSessions = new HashMap<>();

    MockMvcTransport(MockMvc mvc, SimulatedClock clock, LastAssessment assessments) {
        this.mvc = mvc;
        this.clock = clock;
        this.assessments = assessments;
    }

    @Override
    public CallResult send(Session session, Instant at, HttpCall call) {
        clock.set(at);
        assessments.take();
        MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(call.method()), call.path());
        call.params().forEach(builder::param);
        if (call.jsonBody() != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(call.jsonBody());
        }
        builder.with(request -> {
            request.setRemoteAddr(call.clientIp());
            return request;
        });
        MockHttpSession httpSession = httpSessions.get(session.id());
        if (httpSession != null) {
            builder.session(httpSession);
        }
        MvcResult result;
        try {
            result = mvc.perform(builder).andReturn();
        } catch (Exception e) {
            throw new IllegalStateException("call failed: " + call, e);
        }
        remember(session, result.getRequest().getSession(false));

        ThreatAssessment assessment = assessments.take();
        if (assessment != null && assessment.verdict() instanceof Verdict.Flag(String reason)) {
            return new CallResult(result.getResponse().getStatus(), true, reason);
        }
        return new CallResult(result.getResponse().getStatus(), false, null);
    }

    private void remember(Session session, HttpSession httpSession) {
        if (httpSession instanceof MockHttpSession mock && !mock.isInvalid()) {
            httpSessions.put(session.id(), mock);
        } else {
            httpSessions.remove(session.id());
        }
    }
}
