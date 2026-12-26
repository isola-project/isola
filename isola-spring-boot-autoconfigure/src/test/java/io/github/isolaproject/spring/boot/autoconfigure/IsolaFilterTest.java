// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.LoginAttempt;
import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class IsolaFilterTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
    private static final String CLIENT = "198.51.100.4";
    private static final ThreatAssessment ALLOWED =
            new ThreatAssessment(0.2, new Verdict.Allow(), Mode.SHADOW, List.of());

    private final RecordingEngine engine = new RecordingEngine();

    private IsolaFilter filter(List<String> excluded) {
        return filter(excluded, List.of());
    }

    private IsolaFilter filter(List<String> excluded, List<AssessmentListener> listeners) {
        return new IsolaFilter(engine, new DefaultIdentityResolver(TrustedProxies.none(), null),
                new RouteResolver(() -> null), excluded, listeners, InstantSource.fixed(NOW));
    }

    private static MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(CLIENT);
        return request;
    }

    @Test
    void assessesBeforeTheHandlerAndObservesAfterIt() throws Exception {
        MockHttpServletRequest request = request("POST", "/orders");
        request.setContent(new byte[42]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<ThreatAssessment> seenByHandler = new AtomicReference<>();

        filter(List.of()).doFilter(request, response, (req, res) -> {
            assertEquals(1, engine.assessed.size());
            assertTrue(engine.observed.isEmpty());
            seenByHandler.set(IsolaEngine.CURRENT.get());
            res.getOutputStream().write("hello".getBytes(StandardCharsets.US_ASCII));
            ((HttpServletResponse) res).setStatus(201);
        });

        RequestEvent incoming = engine.assessed.getFirst();
        assertEquals(NOW, incoming.timestamp());
        assertEquals(CLIENT, incoming.identity());
        assertEquals(CLIENT, incoming.clientIp());
        assertEquals("POST (unmatched)", incoming.endpointGroup());
        assertEquals(42, incoming.requestBytes());
        assertSame(ALLOWED, seenByHandler.get());
        assertFalse(IsolaEngine.CURRENT.isBound());

        RequestEvent completed = engine.observed.getFirst();
        assertEquals(201, completed.status());
        assertEquals(5, completed.responseBytes());
        assertFalse(completed.latency().isNegative());
        assertEquals("hello", response.getContentAsString());
    }

    @Test
    void excludedPathsAreNotAssessed() throws Exception {
        MockHttpServletRequest request = request("GET", "/app/actuator/health");
        request.setContextPath("/app");
        CountingChain chain = new CountingChain();

        filter(IsolaProperties.DEFAULT_EXCLUDE_PATHS).doFilter(request, new MockHttpServletResponse(), chain);

        assertEquals(1, chain.calls);
        assertTrue(engine.assessed.isEmpty());
        assertTrue(engine.observed.isEmpty());
    }

    @Test
    void otherPathsAreAssessedWhenExclusionsAreConfigured() throws Exception {
        filter(IsolaProperties.DEFAULT_EXCLUDE_PATHS)
                .doFilter(request("GET", "/accounts/1"), new MockHttpServletResponse(), new CountingChain());

        assertEquals(1, engine.assessed.size());
    }

    @Test
    void failsOpenWhenAssessmentThrows() throws Exception {
        engine.failAssess = true;
        CountingChain chain = new CountingChain();

        filter(List.of()).doFilter(request("GET", "/a"), new MockHttpServletResponse(), chain);

        assertEquals(1, chain.calls);
        assertTrue(engine.observed.isEmpty());
    }

    @Test
    void failsOpenWhenObservationThrows() throws Exception {
        engine.failObserve = true;
        CountingChain chain = new CountingChain();

        filter(List.of()).doFilter(request("GET", "/a"), new MockHttpServletResponse(), chain);

        assertEquals(1, chain.calls);
    }

    @Test
    void handlerExceptionsPropagateAndAreObservedAsServerErrors() {
        FilterChain throwing = (req, res) -> {
            throw new IllegalStateException("handler failed");
        };

        assertThrows(IllegalStateException.class,
                () -> filter(List.of()).doFilter(request("GET", "/a"), new MockHttpServletResponse(), throwing));
        assertEquals(IsolaFilter.STATUS_ON_EXCEPTION, engine.observed.getFirst().status());
    }

    @Test
    void checkedHandlerExceptionsKeepTheirType() {
        FilterChain throwing = (req, res) -> {
            throw new IOException("client went away");
        };

        assertThrows(IOException.class,
                () -> filter(List.of()).doFilter(request("GET", "/a"), new MockHttpServletResponse(), throwing));
    }

    @Test
    void listenersReceiveEveryAssessmentBeforeTheHandler() throws Exception {
        List<String> calls = new ArrayList<>();
        AssessmentListener first = (incoming, assessment) -> calls.add("first " + incoming.endpointGroup());
        AssessmentListener second = (incoming, assessment) -> calls.add("second " + (assessment == ALLOWED));

        filter(List.of(), List.of(first, second)).doFilter(request("GET", "/a"), new MockHttpServletResponse(),
                (req, res) -> calls.add("handler"));

        assertEquals(List.of("first GET (unmatched)", "second true", "handler"), calls);
    }

    @Test
    void aFailingListenerDoesNotFailTheRequest() throws Exception {
        List<String> calls = new ArrayList<>();
        AssessmentListener failing = (incoming, assessment) -> {
            throw new IllegalStateException("listener failed");
        };
        AssessmentListener next = (incoming, assessment) -> calls.add("next");
        CountingChain chain = new CountingChain();

        filter(List.of(), List.of(failing, next)).doFilter(request("GET", "/a"), new MockHttpServletResponse(), chain);

        assertEquals(List.of("next"), calls);
        assertEquals(1, chain.calls);
        assertEquals(1, engine.observed.size());
    }

    @Test
    void attachesALoginAttemptMadeDuringTheRequest() throws Exception {
        MockHttpServletRequest request = request("POST", "/api/login");
        LoginAttempt attempt = new LoginAttempt("alice", LoginAttempt.Outcome.FAILED);

        filter(List.of()).doFilter(request, new MockHttpServletResponse(),
                (req, res) -> LoginAttempts.record(req, attempt));

        assertNull(engine.assessed.getFirst().login());
        assertEquals(attempt, engine.observed.getFirst().login());
        assertNull(request.getAttribute(LoginAttempts.ATTRIBUTE));
    }

    @Test
    void requestsWithoutLoginsAreObservedWithoutOne() throws Exception {
        filter(List.of()).doFilter(request("GET", "/a"), new MockHttpServletResponse(), new CountingChain());

        assertNull(engine.observed.getFirst().login());
    }

    @Test
    void asyncRequestsAreObservedWhenTheyComplete() throws Exception {
        MockHttpServletRequest request = request("GET", "/stream");
        request.setAsyncSupported(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<AsyncContext> async = new AtomicReference<>();

        filter(List.of()).doFilter(request, response, (req, res) -> async.set(req.startAsync(req, res)));

        assertTrue(engine.observed.isEmpty());
        AsyncContext context = async.get();
        assertNotNull(context);
        context.getResponse().getWriter().write("done");
        ((MockAsyncContext) context).complete();

        assertEquals(1, engine.observed.size());
    }

    /** Records events and returns {@link #ALLOWED}. */
    private static final class RecordingEngine implements IsolaEngine {

        final List<RequestEvent> assessed = new ArrayList<>();
        final List<RequestEvent> observed = new ArrayList<>();
        boolean failAssess;
        boolean failObserve;

        @Override
        public ThreatAssessment assess(RequestEvent incoming) {
            if (failAssess) {
                throw new IllegalStateException("assess failed");
            }
            assessed.add(incoming);
            return ALLOWED;
        }

        @Override
        public void observe(RequestEvent completed) {
            if (failObserve) {
                throw new IllegalStateException("observe failed");
            }
            observed.add(completed);
        }
    }

    private static final class CountingChain implements FilterChain {

        int calls;

        @Override
        public void doFilter(ServletRequest request, ServletResponse response)
                throws IOException, ServletException {
            calls++;
        }
    }
}
