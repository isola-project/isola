// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.CounterSpec;
import java.util.List;

/**
 * Failed logins over 10 minutes, per identity and per client IP. Targets credential stuffing and
 * brute force.
 */
public final class FailedLoginExtractor implements FeatureExtractor {

    /** Failed logins by this identity in the last 10 minutes. */
    public static final String FAILED_LOGINS_IDENTITY_10M = "failedLogins.identity.10m";

    /** Failed logins from this client IP in the last 10 minutes. */
    public static final String FAILED_LOGINS_CLIENT_IP_10M = "failedLogins.clientIp.10m";

    private static final CounterSpec PER_IDENTITY = Windows.tenMinuteCounter(FAILED_LOGINS_IDENTITY_10M);
    private static final CounterSpec PER_CLIENT_IP = Windows.tenMinuteCounter(FAILED_LOGINS_CLIENT_IP_10M);

    @Override
    public List<String> featureNames() {
        return List.of(FAILED_LOGINS_IDENTITY_10M, FAILED_LOGINS_CLIENT_IP_10M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        return new double[] {
            context.identity().sum(PER_IDENTITY, incoming.timestamp()),
            context.clientIp().sum(PER_CLIENT_IP, incoming.timestamp())
        };
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        if (completed.login() != null && completed.login().failed()) {
            context.identity().add(PER_IDENTITY, completed.timestamp(), 1L);
            context.clientIp().add(PER_CLIENT_IP, completed.timestamp(), 1L);
        }
    }
}
