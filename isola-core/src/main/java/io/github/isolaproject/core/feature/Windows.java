// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.window.CounterSpec;
import io.github.isolaproject.core.window.DistinctSpec;
import java.time.Duration;

/** Window lengths and resolutions shared by the v0.1 feature extractors. */
final class Windows {

    static final Duration ONE_MINUTE = Duration.ofMinutes(1);
    static final Duration TEN_MINUTES = Duration.ofMinutes(10);

    /** 60 buckets: 1-second resolution over 1 minute, 10-second resolution over 10 minutes. */
    static final int COUNTER_BUCKETS = 60;

    /** Distinct items age out in 2-minute steps. */
    static final int DISTINCT_SUB_WINDOWS = 5;

    /** 256 registers: about 6.5% error for large counts, near exact for small ones; 1.3 KB per scope. */
    static final int DISTINCT_PRECISION = 8;

    /** Scope used by per-identity state that is not split by endpoint group. */
    static final String NO_SCOPE = "";

    private Windows() {
    }

    static CounterSpec tenMinuteCounter(String name) {
        return new CounterSpec(name, TEN_MINUTES, COUNTER_BUCKETS);
    }

    static DistinctSpec tenMinuteDistinct(String name) {
        return new DistinctSpec(name, TEN_MINUTES, DISTINCT_SUB_WINDOWS, DISTINCT_PRECISION);
    }
}
