// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TrustedProxiesTest {

    private static final TrustedProxies PROXIES = TrustedProxies.of(List.of("10.0.0.0/8", "192.168.1.7", "fd00::/8"));

    @Test
    void matchesLiteralsAndCidrRanges() {
        assertTrue(PROXIES.isTrusted("10.200.3.4"));
        assertTrue(PROXIES.isTrusted("192.168.1.7"));
        assertTrue(PROXIES.isTrusted("fd12:3456::1"));

        assertFalse(PROXIES.isTrusted("11.0.0.1"));
        assertFalse(PROXIES.isTrusted("192.168.1.8"));
        assertFalse(PROXIES.isTrusted("fe80::1"));
        assertFalse(PROXIES.isTrusted("not-an-ip"));
        assertFalse(PROXIES.isTrusted(null));
    }

    @Test
    void matchesPrefixesThatSplitAByte() {
        TrustedProxies proxies = TrustedProxies.of(List.of("172.16.0.0/12"));

        assertTrue(proxies.isTrusted("172.31.255.255"));
        assertFalse(proxies.isTrusted("172.32.0.0"));
        assertFalse(proxies.isTrusted("172.15.255.255"));
    }

    @Test
    void ignoresForwardedForFromAnUntrustedPeer() {
        assertEquals("203.0.113.9", PROXIES.clientIp("203.0.113.9", List.of("1.2.3.4")));
        assertEquals("203.0.113.9", TrustedProxies.none().clientIp("203.0.113.9", List.of("1.2.3.4")));
    }

    @Test
    void walksForwardedForFromTheRight() {
        // The client prepended a fake address; the trusted proxy appended the real one.
        String client = PROXIES.clientIp("10.0.0.2", List.of("6.6.6.6, 198.51.100.4", "10.1.1.1"));

        assertEquals("198.51.100.4", client);
    }

    @Test
    void usesTheLeftmostHopWhenEveryHopIsTrusted() {
        assertEquals("10.9.9.9", PROXIES.clientIp("10.0.0.2", List.of("10.9.9.9, 10.1.1.1")));
    }

    @Test
    void fallsBackToThePeerWithoutForwardedFor() {
        assertEquals("10.0.0.2", PROXIES.clientIp("10.0.0.2", List.of()));
        assertEquals("10.0.0.2", PROXIES.clientIp("10.0.0.2", List.of(" , ")));
    }

    @Test
    void rejectsHostNamesAndBadPrefixes() {
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.of(List.of("proxy.example.com")));
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.of(List.of("10.0.0.0/33")));
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.of(List.of("10.0.0.0/x")));
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.of(List.of("10.0.0.0/8/1")));
    }
}
