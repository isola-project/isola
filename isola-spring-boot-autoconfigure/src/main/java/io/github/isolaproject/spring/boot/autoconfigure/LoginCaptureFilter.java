// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.LoginAttempt;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Runs before Spring Security's filter chain and makes the current request available to
 * {@link SecurityLoginListener}. Spring Security answers some logins itself (form login, failed
 * HTTP Basic) without passing them on to {@link IsolaFilter}; this filter observes such a login
 * after the response, with the real status code. Logins that did reach {@link IsolaFilter} are
 * observed there instead, never twice.
 */
public class LoginCaptureFilter extends OncePerRequestFilter {

    /** The request being handled, bound around the rest of the filter chain. */
    static final ScopedValue<HttpServletRequest> CURRENT_REQUEST = ScopedValue.newInstance();

    private final IsolaFilter isolaFilter;

    /**
     * Creates the filter.
     *
     * @param isolaFilter observes logins that it did not see itself
     */
    public LoginCaptureFilter(IsolaFilter isolaFilter) {
        this.isolaFilter = Objects.requireNonNull(isolaFilter, "isolaFilter");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long startNanos = System.nanoTime();
        boolean failed = true;
        try {
            runChain(request, response, chain);
            failed = false;
        } finally {
            if (!request.isAsyncStarted()) {
                LoginAttempt attempt = LoginAttempts.take(request);
                if (attempt != null) {
                    int status = failed && response.getStatus() < HttpServletResponse.SC_BAD_REQUEST
                            ? IsolaFilter.STATUS_ON_EXCEPTION
                            : response.getStatus();
                    isolaFilter.observeLogin(request, status, Duration.ofNanos(System.nanoTime() - startNanos), attempt);
                }
            }
        }
    }

    private static void runChain(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            ScopedValue.where(CURRENT_REQUEST, request).call(() -> {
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
}
