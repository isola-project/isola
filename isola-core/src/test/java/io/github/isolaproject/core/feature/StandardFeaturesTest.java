// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import static io.github.isolaproject.core.feature.Events.ACCOUNTS;
import static io.github.isolaproject.core.feature.Events.OK;
import static io.github.isolaproject.core.feature.Events.START;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.LoginAttempt;
import io.github.isolaproject.core.RequestEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Contract checks that every standard extractor must pass. */
class StandardFeaturesTest {

    private static final int TEN_V01_FEATURES_PLUS_SECOND_WINDOWS = 12;
    private static final int WARM_UP_REQUESTS = 20;

    @Test
    void featureNamesAreUniqueAcrossExtractors() {
        Set<String> names = new HashSet<>();
        int total = 0;
        for (FeatureExtractor extractor : StandardFeatures.all()) {
            names.addAll(extractor.featureNames());
            total += extractor.featureNames().size();
        }

        assertEquals(total, names.size());
        assertEquals(TEN_V01_FEATURES_PLUS_SECOND_WINDOWS, total);
    }

    @Test
    void everyExtractorReturnsOneFiniteValuePerNameOnAnEmptyContext() {
        FeatureContext context = Events.context();
        RequestEvent incoming = Events.incoming(START, ACCOUNTS, "1001");
        for (FeatureExtractor extractor : StandardFeatures.all()) {
            assertFiniteVector(extractor, extractor.extract(incoming, context));
        }
    }

    @Test
    void extractingDoesNotChangeTheContext() {
        FeatureContext context = warmedUpContext();
        RequestEvent incoming = Events.incoming(START.plusSeconds(WARM_UP_REQUESTS), ACCOUNTS, "2000");
        for (FeatureExtractor extractor : StandardFeatures.all()) {
            double[] first = extractor.extract(incoming, context);
            double[] second = extractor.extract(incoming, context);
            assertArrayEquals(first, second, extractor.getClass().getSimpleName());
            assertFiniteVector(extractor, first);
        }
    }

    private static FeatureContext warmedUpContext() {
        FeatureContext context = Events.context();
        List<FeatureExtractor> extractors = StandardFeatures.all();
        for (int i = 0; i < WARM_UP_REQUESTS; i++) {
            RequestEvent request = i % 2 == 0
                    ? Events.completed(START.plusSeconds(i), ACCOUNTS, Integer.toString(1000 + i), OK)
                    : Events.login(START.plusSeconds(i), "user" + i, LoginAttempt.Outcome.FAILED);
            for (FeatureExtractor extractor : extractors) {
                extractor.observe(request, context);
            }
        }
        return context;
    }

    private static void assertFiniteVector(FeatureExtractor extractor, double[] values) {
        String name = extractor.getClass().getSimpleName();
        assertEquals(extractor.featureNames().size(), values.length, name);
        for (double value : values) {
            assertTrue(Double.isFinite(value), name + " returned " + value);
        }
    }
}
