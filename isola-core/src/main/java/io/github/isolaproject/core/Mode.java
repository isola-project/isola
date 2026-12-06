// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

/**
 * How Isola treats an endpoint group. Every group starts in {@link #LEARNING}; only
 * {@link #ENFORCE} can throttle or block, and it is always an explicit opt-in.
 */
public enum Mode {

    /** Features are recorded, nothing is scored by the model; guard rules may still flag. */
    LEARNING,

    /** Every request is scored and may be flagged, but nothing is throttled or blocked. */
    SHADOW,

    /** Flag, throttle and block thresholds apply. */
    ENFORCE;

    /**
     * Whether this mode may act on a request beyond flagging it.
     *
     * @return {@code true} only for {@link #ENFORCE}
     */
    public boolean mayEnforce() {
        return this == ENFORCE;
    }
}
