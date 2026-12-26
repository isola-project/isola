// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class DefaultIdentityResolverTest {

    private static final String API_KEY_HEADER = "X-API-Key";
    private static final String CLIENT = "198.51.100.4";

    private final DefaultIdentityResolver resolver =
            new DefaultIdentityResolver(TrustedProxies.of(List.of("10.0.0.0/8")), API_KEY_HEADER);

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/accounts/1");
        request.setRemoteAddr(CLIENT);
        return request;
    }

    @Test
    void prefersTheAuthenticatedPrincipal() {
        MockHttpServletRequest request = request();
        request.setUserPrincipal(() -> "alice");
        request.addHeader(API_KEY_HEADER, "k-123");

        CallerIdentity caller = resolver.resolve(request);

        assertEquals(new CallerIdentity("user:alice", CLIENT), caller);
        assertFalse(caller.isAnonymous());
    }

    @Test
    void fallsBackToTheApiKey() {
        MockHttpServletRequest request = request();
        request.addHeader(API_KEY_HEADER, " k-123 ");

        assertEquals(new CallerIdentity("api-key:k-123", CLIENT), resolver.resolve(request));
    }

    @Test
    void anonymousCallersAreIdentifiedByTheirAddress() {
        CallerIdentity caller = resolver.resolve(request());

        assertEquals(CallerIdentity.anonymous(CLIENT), caller);
        assertTrue(caller.isAnonymous());
    }

    @Test
    void ignoresApiKeysWhenNoHeaderIsConfigured() {
        DefaultIdentityResolver noKeys = new DefaultIdentityResolver(TrustedProxies.none(), " ");
        MockHttpServletRequest request = request();
        request.addHeader(API_KEY_HEADER, "k-123");

        assertTrue(noKeys.resolve(request).isAnonymous());
    }

    @Test
    void blankPrincipalNamesAreIgnored() {
        MockHttpServletRequest request = request();
        request.setUserPrincipal(() -> " ");

        assertTrue(resolver.resolve(request).isAnonymous());
    }

    @Test
    void resolvesTheClientBehindATrustedProxy() {
        MockHttpServletRequest request = request();
        request.setRemoteAddr("10.0.0.2");
        request.addHeader(DefaultIdentityResolver.FORWARDED_FOR_HEADER, "6.6.6.6, " + CLIENT);

        assertEquals(CallerIdentity.anonymous(CLIENT), resolver.resolve(request));
    }

    @Test
    void ignoresForwardedForFromAnUntrustedPeer() {
        MockHttpServletRequest request = request();
        request.addHeader(DefaultIdentityResolver.FORWARDED_FOR_HEADER, "6.6.6.6");

        assertEquals(CallerIdentity.anonymous(CLIENT), resolver.resolve(request));
    }
}
