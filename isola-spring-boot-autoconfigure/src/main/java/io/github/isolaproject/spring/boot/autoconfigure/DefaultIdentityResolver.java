// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Objects;

/**
 * Identifies the caller by, in order: the authenticated principal, the configured API key
 * header, the client IP. Principals and API keys are prefixed with their kind, so a user named
 * like an API key, or like an IP address, never shares its history.
 */
public final class DefaultIdentityResolver implements IdentityResolver {

    /** Prefix of identities taken from the authenticated principal. */
    public static final String PRINCIPAL_PREFIX = "user:";

    /** Prefix of identities taken from the API key header. */
    public static final String API_KEY_PREFIX = "api-key:";

    /** Header carrying the client chain when behind trusted proxies. */
    public static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";

    private final TrustedProxies trustedProxies;
    private final String apiKeyHeader;

    /**
     * Creates a resolver.
     *
     * @param trustedProxies proxies whose {@code X-Forwarded-For} header is trusted
     * @param apiKeyHeader   header that carries an API key, or {@code null} to ignore API keys
     */
    public DefaultIdentityResolver(TrustedProxies trustedProxies, String apiKeyHeader) {
        this.trustedProxies = Objects.requireNonNull(trustedProxies, "trustedProxies");
        this.apiKeyHeader = apiKeyHeader == null || apiKeyHeader.isBlank() ? null : apiKeyHeader.strip();
    }

    @Override
    public CallerIdentity resolve(HttpServletRequest request) {
        String clientIp = clientIp(request);
        Principal principal = request.getUserPrincipal();
        if (principal != null && hasText(principal.getName())) {
            return new CallerIdentity(PRINCIPAL_PREFIX + principal.getName(), clientIp);
        }
        if (apiKeyHeader != null) {
            String apiKey = request.getHeader(apiKeyHeader);
            if (hasText(apiKey)) {
                return new CallerIdentity(API_KEY_PREFIX + apiKey.strip(), clientIp);
            }
        }
        return CallerIdentity.anonymous(clientIp);
    }

    private String clientIp(HttpServletRequest request) {
        Enumeration<String> headers = request.getHeaders(FORWARDED_FOR_HEADER);
        List<String> forwardedFor = headers == null ? List.of() : Collections.list(headers);
        return trustedProxies.clientIp(request.getRemoteAddr(), forwardedFor);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
