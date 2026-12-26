// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.window.DistinctSpec;
import java.util.List;

/**
 * Distinct usernames tried from the client IP over 10 minutes, whatever the outcome. One address
 * cycling through many accounts is the signature of credential stuffing.
 */
public final class DistinctUsernamesExtractor implements FeatureExtractor {

    /** Distinct usernames tried from this client IP in the last 10 minutes. */
    public static final String DISTINCT_USERNAMES_CLIENT_IP_10M = "distinctUsernames.clientIp.10m";

    private static final DistinctSpec USERNAMES = Windows.tenMinuteDistinct(DISTINCT_USERNAMES_CLIENT_IP_10M);

    @Override
    public List<String> featureNames() {
        return List.of(DISTINCT_USERNAMES_CLIENT_IP_10M);
    }

    @Override
    public double[] extract(RequestEvent incoming, FeatureContext context) {
        return new double[] {context.clientIp().distinct(USERNAMES, Windows.NO_SCOPE, incoming.timestamp())};
    }

    @Override
    public void observe(RequestEvent completed, FeatureContext context) {
        if (completed.login() != null) {
            context.clientIp().addDistinct(
                    USERNAMES, Windows.NO_SCOPE, completed.login().username(), completed.timestamp());
        }
    }
}
