// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.time.Duration;
import java.util.Objects;

/**
 * Declares a {@link SlidingCounter} kept per identity. Feature extractors define their specs as
 * constants, so the set of counters, and therefore memory per identity, is fixed.
 *
 * @param name    unique name, for example {@code requests.10m}
 * @param window  window length, a whole multiple of {@code buckets} milliseconds
 * @param buckets number of buckets the window is split into
 */
public record CounterSpec(String name, Duration window, int buckets) {

    public CounterSpec {
        requireName(name);
        BucketRing.bucketWidthMillis(window, buckets);
    }

    static void requireName(String name) {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
    }
}
