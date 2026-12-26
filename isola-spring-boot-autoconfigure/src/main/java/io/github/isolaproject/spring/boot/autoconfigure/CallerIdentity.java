// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import java.util.Objects;

/**
 * Who sent a request. Both values are hashed by the engine before storage.
 *
 * @param identity the caller: a principal, an API key, or the client IP itself for anonymous
 *                 callers
 * @param clientIp the client's network address after trusted-proxy resolution
 */
public record CallerIdentity(String identity, String clientIp) {

    public CallerIdentity {
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(clientIp, "clientIp");
    }

    /**
     * An anonymous caller, identified by its address only.
     *
     * @param clientIp the client's network address
     * @return a caller whose identity is its address
     */
    public static CallerIdentity anonymous(String clientIp) {
        return new CallerIdentity(clientIp, clientIp);
    }

    /**
     * Whether the caller is identified by its address only.
     *
     * @return {@code true} when the identity is the client IP
     */
    public boolean isAnonymous() {
        return identity.equals(clientIp);
    }
}
