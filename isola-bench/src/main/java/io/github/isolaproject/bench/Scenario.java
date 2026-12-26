// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Shape of a benchmark run. Normal traffic runs for the whole {@code duration}; Isola learns and
 * calibrates during the first {@code evaluationStart}, and only sessions that start afterwards
 * are scored. Attacks start at random times in the evaluation window.
 *
 * @param seed                    random seed; the same seed gives the same traffic
 * @param start                   simulated start time
 * @param duration                total simulated time
 * @param evaluationStart         offset from {@code start} where scoring begins
 * @param customerSessionsPerHour mean arrival rate of customer sessions
 * @param visitorSessionsPerHour  mean arrival rate of visitor sessions
 * @param gatedAttacksPerClass    sessions per gated attack class (split across its kinds)
 * @param slowAttacksPerKind      sessions per informational (slow or rotating) kind
 */
public record Scenario(long seed, Instant start, Duration duration, Duration evaluationStart,
        double customerSessionsPerHour, double visitorSessionsPerHour, int gatedAttacksPerClass,
        int slowAttacksPerKind) {

    /** Default seed. */
    public static final long DEFAULT_SEED = 20261226L;

    /** Default simulated start. */
    public static final Instant DEFAULT_START = Instant.parse("2026-01-05T00:00:00Z");

    public Scenario {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(duration, "duration");
        Objects.requireNonNull(evaluationStart, "evaluationStart");
        if (evaluationStart.isNegative() || evaluationStart.compareTo(duration) >= 0) {
            throw new IllegalArgumentException("evaluationStart must be within duration");
        }
        if (customerSessionsPerHour <= 0 || visitorSessionsPerHour <= 0) {
            throw new IllegalArgumentException("session rates must be positive");
        }
        if (gatedAttacksPerClass < 0 || slowAttacksPerKind < 0) {
            throw new IllegalArgumentException("attack counts must not be negative");
        }
    }

    /**
     * The CI scenario: two simulated days, scoring on the second.
     *
     * @return the default scenario
     */
    public static Scenario defaults() {
        return new Scenario(DEFAULT_SEED, DEFAULT_START, Duration.ofHours(48), Duration.ofHours(24), 70, 40, 40, 20);
    }

    /**
     * Scales traffic volume, for quick runs or larger ones.
     *
     * @param factor multiplier for session rates and attack counts
     * @return the scaled scenario
     */
    public Scenario scaled(double factor) {
        if (!(factor > 0)) {
            throw new IllegalArgumentException("factor must be positive: " + factor);
        }
        return new Scenario(seed, start, duration, evaluationStart, customerSessionsPerHour * factor,
                visitorSessionsPerHour * factor, (int) Math.ceil(gatedAttacksPerClass * factor),
                (int) Math.ceil(slowAttacksPerKind * factor));
    }

    /**
     * When scoring begins.
     *
     * @return the absolute evaluation start
     */
    public Instant evaluationStartTime() {
        return start.plus(evaluationStart);
    }

    /**
     * When the run ends.
     *
     * @return the absolute end
     */
    public Instant end() {
        return start.plus(duration);
    }
}
