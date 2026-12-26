// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import io.github.isolaproject.core.feature.DistinctUsernamesExtractor;
import io.github.isolaproject.core.feature.FailedLoginExtractor;
import io.github.isolaproject.core.feature.RequestRateExtractor;
import java.util.List;
import java.util.Objects;

/**
 * A fixed limit on one feature that flags a request whatever the model says. Guard rules work from
 * the first request, so they also protect endpoint groups that are still learning or have too
 * little traffic to ever leave learning.
 *
 * @param name    short name used in flag reasons
 * @param feature name of the feature it checks
 * @param limit   the rule fires when the feature reaches this value; positive and finite
 */
public record GuardRule(String name, String feature, double limit) {

    /** Default limit on failed logins from one client IP in 10 minutes. */
    public static final double DEFAULT_FAILED_LOGINS_PER_IP = 50;

    /** Default limit on failed logins by one identity in 10 minutes. */
    public static final double DEFAULT_FAILED_LOGINS_PER_IDENTITY = 20;

    /** Default limit on distinct usernames tried from one client IP in 10 minutes. */
    public static final double DEFAULT_USERNAMES_PER_IP = 20;

    /** Default limit on requests by one identity in 1 minute (10 per second sustained). */
    public static final double DEFAULT_REQUESTS_PER_MINUTE = 600;

    public GuardRule {
        requireNotBlank("name", name);
        requireNotBlank("feature", feature);
        if (!(limit > 0) || !Double.isFinite(limit)) {
            throw new IllegalArgumentException("limit must be positive and finite: " + limit);
        }
    }

    /**
     * Conservative defaults for brute force, credential stuffing and floods. They are meant to
     * catch only blatant abuse; the model handles the subtle cases.
     *
     * @return the default rules
     */
    public static List<GuardRule> defaults() {
        return List.of(
                new GuardRule("failed-logins-per-ip",
                        FailedLoginExtractor.FAILED_LOGINS_CLIENT_IP_10M, DEFAULT_FAILED_LOGINS_PER_IP),
                new GuardRule("failed-logins-per-identity",
                        FailedLoginExtractor.FAILED_LOGINS_IDENTITY_10M, DEFAULT_FAILED_LOGINS_PER_IDENTITY),
                new GuardRule("usernames-per-ip",
                        DistinctUsernamesExtractor.DISTINCT_USERNAMES_CLIENT_IP_10M, DEFAULT_USERNAMES_PER_IP),
                new GuardRule("request-flood",
                        RequestRateExtractor.REQUESTS_1M, DEFAULT_REQUESTS_PER_MINUTE));
    }

    /**
     * Whether the rule fires for a feature value.
     *
     * @param value the feature's value
     * @return {@code true} when the value reaches the limit
     */
    public boolean firesOn(double value) {
        return value >= limit;
    }

    private static void requireNotBlank(String field, String value) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
    }
}
