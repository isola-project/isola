// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import java.util.Objects;

/**
 * Where a request goes, as Isola sees it.
 *
 * @param endpointGroup HTTP method and route pattern, for example {@code GET /accounts/{id}}
 * @param objectId      value of the route's last path variable, or {@code null} when there is none
 * @param ignored       whether the handler is annotated with {@link IsolaIgnore}
 */
public record Route(String endpointGroup, String objectId, boolean ignored) {

    public Route {
        Objects.requireNonNull(endpointGroup, "endpointGroup");
    }

    /**
     * A route that Isola assesses.
     *
     * @param endpointGroup the endpoint group
     * @param objectId      the object ID, or {@code null}
     */
    public Route(String endpointGroup, String objectId) {
        this(endpointGroup, objectId, false);
    }
}
