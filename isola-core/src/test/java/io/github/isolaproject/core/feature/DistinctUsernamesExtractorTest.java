// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.LOGIN;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.LoginAttempt.Outcome;
import org.junit.jupiter.api.Test;

class DistinctUsernamesExtractorTest {

    private static final int RETRIES = 10;
    private static final int STUFFED_USERNAMES = 100;
    private static final double STUFFING_FLOOR = 80.0;

    private final DistinctUsernamesExtractor extractor = new DistinctUsernamesExtractor();

    @Test
    void oneUserRetryingCountsOnce() {
        FeatureContext context = Events.context();
        for (int i = 0; i < RETRIES; i++) {
            extractor.observe(Events.login(START.plusSeconds(i), "alice", Outcome.FAILED), context);
        }

        assertEquals(1.0, value(context, RETRIES));
    }

    @Test
    void credentialStuffingTriesManyUsernamesWhateverTheOutcome() {
        FeatureContext context = Events.context();
        for (int i = 0; i < STUFFED_USERNAMES; i++) {
            Outcome outcome = i % 2 == 0 ? Outcome.FAILED : Outcome.SUCCEEDED;
            extractor.observe(Events.login(START.plusSeconds(i), "user" + i, outcome), context);
        }

        double value = value(context, STUFFED_USERNAMES);
        assertTrue(value > STUFFING_FLOOR, "distinct usernames " + value);
    }

    @Test
    void requestsWithoutLoginAttemptsAreIgnored() {
        FeatureContext context = Events.context();
        extractor.observe(Events.completed(START, ACCOUNTS, "1001", OK), context);

        assertEquals(0.0, value(context, 1));
    }

    private double value(FeatureContext context, int second) {
        return extractor.extract(Events.incoming(START.plusSeconds(second), LOGIN, null), context)[0];
    }
}
