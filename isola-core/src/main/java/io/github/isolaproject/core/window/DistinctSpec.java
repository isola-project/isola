// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.time.Duration;

/**
 * Declares a {@link SlidingDistinctCounter} kept per identity and per scope (usually the endpoint
 * group). Memory per scope is {@code subWindows * 2^precision} bytes.
 *
 * @param name       unique name, for example {@code objectIds.10m}
 * @param window     window length, a whole multiple of {@code subWindows} milliseconds
 * @param subWindows number of sub-windows; items age out one sub-window at a time
 * @param precision  HyperLogLog precision of each sub-window
 */
public record DistinctSpec(String name, Duration window, int subWindows, int precision) {

    public DistinctSpec {
        CounterSpec.requireName(name);
        BucketRing.bucketWidthMillis(window, subWindows);
        HyperLogLog.requireValidPrecision(precision);
    }
}
