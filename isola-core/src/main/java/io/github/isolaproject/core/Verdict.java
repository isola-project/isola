// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import java.time.Duration;
import java.util.Objects;

/** What Isola decided to do with a request. */
public sealed interface Verdict permits Verdict.Allow, Verdict.Flag, Verdict.Throttle, Verdict.Block {

    /** The request proceeds and nothing is reported. */
    record Allow() implements Verdict {
    }

    /**
     * The request proceeds but is reported through logs, metrics and events.
     *
     * @param reason short human-readable reason, for example the top deviating feature
     */
    record Flag(String reason) implements Verdict {
        public Flag {
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("reason must not be blank");
            }
        }
    }

    /**
     * The caller is asked to slow down.
     *
     * @param retryAfter how long the caller should wait; must be positive
     */
    record Throttle(Duration retryAfter) implements Verdict {
        public Throttle {
            Objects.requireNonNull(retryAfter, "retryAfter");
            if (retryAfter.isNegative() || retryAfter.isZero()) {
                throw new IllegalArgumentException("retryAfter must be positive: " + retryAfter);
            }
        }
    }

    /**
     * The request is rejected before it reaches the handler.
     *
     * @param httpStatus status to return; must be a 4xx or 5xx code
     */
    record Block(int httpStatus) implements Verdict {

        private static final int MIN_ERROR_STATUS = 400;
        private static final int MAX_ERROR_STATUS = 599;

        public Block {
            if (httpStatus < MIN_ERROR_STATUS || httpStatus > MAX_ERROR_STATUS) {
                throw new IllegalArgumentException("httpStatus must be between "
                        + MIN_ERROR_STATUS + " and " + MAX_ERROR_STATUS + ": " + httpStatus);
            }
        }
    }
}
