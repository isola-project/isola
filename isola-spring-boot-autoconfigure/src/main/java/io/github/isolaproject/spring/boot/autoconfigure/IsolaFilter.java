// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.LoginAttempt;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.server.PathContainer;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Servlet filter that assesses each request before the handler, binds
 * {@link IsolaEngine#CURRENT} around the rest of the chain, and observes the completed request
 * (status, response size, latency) so it feeds the caller's next assessment.
 *
 * <p>Never reads bodies, headers other than the identity ones, or query strings. Fails open: if
 * anything in Isola throws, the request proceeds unassessed. In learning and shadow modes the
 * filter never changes the response.
 */
public class IsolaFilter extends OncePerRequestFilter {

    /**
     * Endpoint group of logins that Spring Security answered itself on a path without a handler,
     * for example form login's {@code POST /login}.
     */
    public static final String LOGIN_GROUP = "(login)";

    private static final String UNMATCHED_SUFFIX = " " + RouteResolver.UNMATCHED;

    /** Status recorded when the handler threw and no error status was set. */
    static final int STATUS_ON_EXCEPTION = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;

    private static final Logger LOG = LogManager.getLogger(IsolaFilter.class);
    private static final PathPatternParser PATTERNS = PathPatternParser.defaultInstance;

    private final IsolaEngine engine;
    private final IdentityResolver identityResolver;
    private final RouteResolver routeResolver;
    private final List<PathPattern> excludedPaths;
    private final List<AssessmentListener> listeners;
    private final InstantSource clock;

    /**
     * Creates the filter.
     *
     * @param engine           the engine
     * @param identityResolver resolves the caller
     * @param routeResolver    resolves the endpoint group and object ID
     * @param excludedPaths    path patterns (relative to the context path) that are not assessed
     * @param listeners        notified after every assessment, in order
     * @param clock            source of request timestamps
     */
    public IsolaFilter(IsolaEngine engine, IdentityResolver identityResolver, RouteResolver routeResolver,
            List<String> excludedPaths, List<AssessmentListener> listeners, InstantSource clock) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.identityResolver = Objects.requireNonNull(identityResolver, "identityResolver");
        this.routeResolver = Objects.requireNonNull(routeResolver, "routeResolver");
        this.excludedPaths = excludedPaths.stream().map(PATTERNS::parse).toList();
        this.listeners = List.copyOf(listeners);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (excludedPaths.isEmpty()) {
            return false;
        }
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = contextPath != null && uri.startsWith(contextPath) ? uri.substring(contextPath.length()) : uri;
        PathContainer container = PathContainer.parsePath(path.isEmpty() ? "/" : path);
        for (PathPattern pattern : excludedPaths) {
            if (pattern.matches(container)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long startNanos = System.nanoTime();
        RequestEvent incoming = null;
        ThreatAssessment assessment = null;
        try {
            Route route = routeResolver.resolve(request);
            if (!route.ignored()) {
                CallerIdentity caller = identityResolver.resolve(request);
                incoming = RequestEvent.incoming(clock.instant(), caller.identity(), caller.clientIp(),
                        route.endpointGroup(), route.objectId(), Math.max(0L, request.getContentLengthLong()));
                assessment = engine.assess(incoming);
            }
        } catch (RuntimeException e) {
            LOG.warn("Isola could not assess a request; allowing it", e);
            assessment = null;
        }
        if (assessment == null) {
            // Ignored handler, or Isola failed: run the chain untouched.
            chain.doFilter(request, response);
            return;
        }

        logFlag(incoming, assessment);
        notifyListeners(incoming, assessment);

        CountingResponse counting = new CountingResponse(response);
        boolean failed = true;
        try {
            runChain(assessment, request, counting, chain);
            failed = false;
        } finally {
            if (request.isAsyncStarted()) {
                request.getAsyncContext().addListener(new ObserveOnComplete(request, incoming, counting, startNanos));
            } else {
                observe(request, incoming, counting, failed, startNanos);
            }
        }
    }

    private static void runChain(ThreatAssessment assessment, HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        try {
            ScopedValue.where(IsolaEngine.CURRENT, assessment).call(() -> {
                chain.doFilter(request, response);
                return null;
            });
        } catch (IOException | ServletException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            // FilterChain.doFilter declares only the two checked exceptions above.
            throw new ServletException(e);
        }
    }

    private void observe(HttpServletRequest request, RequestEvent incoming, CountingResponse response, boolean failed,
            long startNanos) {
        try {
            int status = response.getStatus();
            if (failed && status < HttpServletResponse.SC_BAD_REQUEST) {
                status = STATUS_ON_EXCEPTION;
            }
            Duration latency = Duration.ofNanos(System.nanoTime() - startNanos);
            // A login made while handling this request (Basic auth, a login controller) is observed with it.
            LoginAttempt login = LoginAttempts.take(request);
            engine.observe(incoming.completed(status, response.count(), latency).withLogin(login));
        } catch (RuntimeException e) {
            LOG.warn("Isola could not observe a completed request", e);
        }
    }

    /**
     * Assesses and observes a login that never reached this filter, because an earlier filter
     * (Spring Security) answered it. Called by {@link LoginCaptureFilter} after the response.
     * Fails open.
     *
     * @param request the login request
     * @param status  the response status
     * @param latency time spent handling the request
     * @param attempt the login attempt with its outcome
     */
    void observeLogin(HttpServletRequest request, int status, Duration latency, LoginAttempt attempt) {
        try {
            Route route = routeResolver.resolve(request);
            String group = route.endpointGroup().endsWith(UNMATCHED_SUFFIX) ? LOGIN_GROUP : route.endpointGroup();
            CallerIdentity caller = identityResolver.resolve(request);
            RequestEvent incoming = RequestEvent.incoming(clock.instant(), caller.identity(), caller.clientIp(),
                    group, route.objectId(), Math.max(0L, request.getContentLengthLong()));
            ThreatAssessment assessment = engine.assess(incoming);
            logFlag(incoming, assessment);
            notifyListeners(incoming, assessment);
            engine.observe(incoming.completed(status, 0L, latency).withLogin(attempt));
        } catch (RuntimeException e) {
            LOG.warn("Isola could not observe a login", e);
        }
    }

    /** Logs flagged requests, without the caller's identity. */
    private static void logFlag(RequestEvent incoming, ThreatAssessment assessment) {
        if (assessment.verdict() instanceof Verdict.Flag(String reason)) {
            LOG.info("Request flagged: endpointGroup={}, mode={}, score={}, reason={}",
                    incoming.endpointGroup(), assessment.mode(), assessment.score(), reason);
        }
    }

    private void notifyListeners(RequestEvent incoming, ThreatAssessment assessment) {
        for (AssessmentListener listener : listeners) {
            try {
                listener.onAssessment(incoming, assessment);
            } catch (RuntimeException e) {
                LOG.warn("Assessment listener failed: listener={}", listener.getClass().getName(), e);
            }
        }
    }

    /** Observes an asynchronous request once its response is complete. */
    private final class ObserveOnComplete implements AsyncListener {

        private final HttpServletRequest request;
        private final RequestEvent incoming;
        private final CountingResponse response;
        private final long startNanos;
        private volatile boolean failed;

        ObserveOnComplete(HttpServletRequest request, RequestEvent incoming, CountingResponse response, long startNanos) {
            this.request = request;
            this.incoming = incoming;
            this.response = response;
            this.startNanos = startNanos;
        }

        @Override
        public void onComplete(AsyncEvent event) {
            observe(request, incoming, response, failed, startNanos);
        }

        @Override
        public void onTimeout(AsyncEvent event) {
            failed = true;
        }

        @Override
        public void onError(AsyncEvent event) {
            failed = true;
        }

        @Override
        public void onStartAsync(AsyncEvent event) {
            event.getAsyncContext().addListener(this);
        }
    }
}
