// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

/**
 * What happened to one call.
 *
 * @param status  HTTP status of the response
 * @param flagged whether Isola flagged the request
 * @param reason  the flag reason, or {@code null} when not flagged
 */
public record CallResult(int status, boolean flagged, String reason) {
}
