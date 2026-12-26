// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import io.github.isolaproject.core.window.EndpointStats;
import io.github.isolaproject.core.window.IdentityWindow;
import java.util.Objects;

/**
 * The state a {@link FeatureExtractor} reads and updates for one request.
 *
 * <p>When a caller is identified by IP only, {@code identity} and {@code clientIp} may be the same
 * window; extractors therefore use different specs for per-identity and per-IP state, so nothing
 * is counted twice under one name.
 *
 * @param identity window of the resolved caller
 * @param clientIp window of the client IP
 * @param endpoint baseline statistics of the request's endpoint group
 */
public record FeatureContext(IdentityWindow identity, IdentityWindow clientIp, EndpointStats endpoint) {

    public FeatureContext {
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(clientIp, "clientIp");
        Objects.requireNonNull(endpoint, "endpoint");
    }
}
