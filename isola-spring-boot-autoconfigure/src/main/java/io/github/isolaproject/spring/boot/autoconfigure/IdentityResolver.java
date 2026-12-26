// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Decides who sent a servlet request. Declare a bean of this type to replace the default, which
 * uses the authenticated principal, then an API key header, then the client IP.
 */
@FunctionalInterface
public interface IdentityResolver {

    /**
     * Resolves the caller. Must be fast and must not read the request body.
     *
     * @param request the incoming request
     * @return the caller; never {@code null}
     */
    CallerIdentity resolve(HttpServletRequest request);
}
