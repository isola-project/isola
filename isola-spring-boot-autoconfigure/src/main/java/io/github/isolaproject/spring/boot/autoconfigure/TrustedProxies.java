// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Resolves the client address behind a chain of trusted reverse proxies. {@code X-Forwarded-For}
 * is honored only when the direct peer is a trusted proxy, and is walked from the right, so a
 * client cannot spoof its address by sending the header itself.
 *
 * <p>Only IP literals and CIDR ranges are accepted; host names are rejected so that no DNS lookup
 * ever happens on the request path.
 */
public final class TrustedProxies {

    private static final String CIDR_SEPARATOR = "/";
    private static final String LIST_SEPARATOR = ",";
    private static final int BITS_PER_BYTE = 8;
    private static final int BYTE_MASK = 0xFF;

    private static final TrustedProxies NONE = new TrustedProxies(List.of());

    private final List<Range> ranges;

    private TrustedProxies(List<Range> ranges) {
        this.ranges = List.copyOf(ranges);
    }

    /**
     * Parses trusted proxy addresses.
     *
     * @param addresses IP literals or CIDR ranges, for example {@code 10.0.0.0/8} or {@code ::1}
     * @return the trusted proxies
     * @throws IllegalArgumentException if an entry is not an IP literal or a valid CIDR range
     */
    public static TrustedProxies of(List<String> addresses) {
        Objects.requireNonNull(addresses, "addresses");
        if (addresses.isEmpty()) {
            return NONE;
        }
        List<Range> parsed = new ArrayList<>(addresses.size());
        for (String address : addresses) {
            parsed.add(Range.parse(address));
        }
        return new TrustedProxies(parsed);
    }

    /**
     * Trusts no proxy: the direct peer is always the client.
     *
     * @return an empty list of trusted proxies
     */
    public static TrustedProxies none() {
        return NONE;
    }

    /**
     * Whether an address belongs to a trusted proxy.
     *
     * @param address an IP literal; anything else is untrusted
     * @return {@code true} if a configured range contains it
     */
    public boolean isTrusted(String address) {
        if (ranges.isEmpty()) {
            return false;
        }
        byte[] bytes = literal(address);
        if (bytes == null) {
            return false;
        }
        for (Range range : ranges) {
            if (range.contains(bytes)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves the client address.
     *
     * @param remoteAddress the direct peer's address
     * @param forwardedFor  values of the {@code X-Forwarded-For} header, each possibly a
     *                      comma-separated list; may be empty
     * @return the first untrusted address walking from the peer back towards the client, or the
     *         leftmost forwarded address when every hop is trusted
     */
    public String clientIp(String remoteAddress, List<String> forwardedFor) {
        if (!isTrusted(remoteAddress) || forwardedFor.isEmpty()) {
            return remoteAddress;
        }
        List<String> hops = new ArrayList<>();
        for (String value : forwardedFor) {
            for (String hop : value.split(LIST_SEPARATOR)) {
                String trimmed = hop.strip();
                if (!trimmed.isEmpty()) {
                    hops.add(trimmed);
                }
            }
        }
        for (int i = hops.size() - 1; i >= 0; i--) {
            String hop = hops.get(i);
            if (!isTrusted(hop)) {
                // An untrusted hop that is not an IP literal is still the boundary; report it as is.
                return hop;
            }
        }
        return hops.isEmpty() ? remoteAddress : hops.getFirst();
    }

    private static byte[] literal(String address) {
        if (address == null || address.isBlank()) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(address.strip()).getAddress();
        } catch (IllegalArgumentException notALiteral) {
            return null;
        }
    }

    private record Range(byte[] network, int prefixLength) {

        static Range parse(String text) {
            Objects.requireNonNull(text, "trusted proxy");
            String[] parts = text.strip().split(CIDR_SEPARATOR, -1);
            if (parts.length > 2) {
                throw new IllegalArgumentException("not an IP address or CIDR range: " + text);
            }
            byte[] network = literal(parts[0]);
            if (network == null) {
                throw new IllegalArgumentException("not an IP address or CIDR range: " + text);
            }
            int maxBits = network.length * BITS_PER_BYTE;
            int prefix = maxBits;
            if (parts.length == 2) {
                try {
                    prefix = Integer.parseInt(parts[1]);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("invalid CIDR prefix: " + text, e);
                }
                if (prefix < 0 || prefix > maxBits) {
                    throw new IllegalArgumentException("invalid CIDR prefix: " + text);
                }
            }
            return new Range(network, prefix);
        }

        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int fullBytes = prefixLength / BITS_PER_BYTE;
            for (int i = 0; i < fullBytes; i++) {
                if (address[i] != network[i]) {
                    return false;
                }
            }
            int remainingBits = prefixLength % BITS_PER_BYTE;
            if (remainingBits == 0) {
                return true;
            }
            int mask = (BYTE_MASK << (BITS_PER_BYTE - remainingBits)) & BYTE_MASK;
            return (address[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }
}
