// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.LOGIN;
import static io.github.isolaproject.core.feature.Events.START;
import static io.github.isolaproject.core.feature.Events.UNAUTHORIZED;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.LoginAttempt.Outcome;
import org.junit.jupiter.api.Test;

class FailedLoginExtractorTest {

    private final FailedLoginExtractor extractor = new FailedLoginExtractor();

    @Test
    void countsOnlyFailedLoginAttempts() {
        FeatureContext context = Events.context();
        extractor.observe(Events.login(START, "alice", Outcome.FAILED), context);
        extractor.observe(Events.login(START.plusSeconds(1), "alice", Outcome.FAILED), context);
        extractor.observe(Events.login(START.plusSeconds(2), "alice", Outcome.SUCCEEDED), context);
        // A 401 on an ordinary endpoint is not a login attempt.
        extractor.observe(Events.completed(START.plusSeconds(3), ACCOUNTS, null, UNAUTHORIZED), context);

        assertArrayEquals(new double[] {2, 2}, values(context, 4));
    }

    @Test
    void sharedWindowForIpOnlyCallersCountsEachFailureOncePerFeature() {
        FeatureContext context = Events.ipOnlyContext();
        extractor.observe(Events.login(START, "alice", Outcome.FAILED), context);

        assertArrayEquals(new double[] {1, 1}, values(context, 1));
    }

    private double[] values(FeatureContext context, int second) {
        return extractor.extract(Events.incoming(START.plusSeconds(second), LOGIN, null), context);
    }
}
