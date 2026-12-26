// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.feature.StandardFeatures;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EngineConfigTest {

    @Test
    void defaultsMatchTheDocumentedValues() {
        EngineConfig config = EngineConfig.defaults();

        assertEquals(Duration.ofDays(7), config.minLearningDuration());
        assertEquals(5_000, config.minLearningSamples());
        assertEquals(0.999, config.flagQuantile());
        assertEquals(Duration.ofHours(24), config.retrainInterval());
        assertEquals(GuardRule.defaults(), config.guardRules());
        assertEquals(5, config.anomaliesToFlag());
        assertEquals(1, config.withAnomaliesToFlag(1).anomaliesToFlag());
    }

    @Test
    void defaultGuardRulesCheckStandardFeatures() {
        Set<String> names = new HashSet<>();
        StandardFeatures.all().forEach(extractor -> names.addAll(extractor.featureNames()));

        for (GuardRule rule : GuardRule.defaults()) {
            assertTrue(names.contains(rule.feature()), rule.feature());
        }
    }

    @Test
    void guardRuleFiresAtItsLimit() {
        GuardRule rule = new GuardRule("r", "f", 10);

        assertFalse(rule.firesOn(9.99));
        assertTrue(rule.firesOn(10));
    }

    @Test
    void rejectsInvalidValues() {
        EngineConfig config = EngineConfig.defaults();

        assertThrows(IllegalArgumentException.class, () -> config.withLearningGates(Duration.ZERO, 1));
        assertThrows(IllegalArgumentException.class, () -> config.withLearningGates(Duration.ofDays(1), 0));
        assertThrows(IllegalArgumentException.class, () -> config.withCalibrationScores(0));
        assertThrows(IllegalArgumentException.class, () -> config.withLimits(0, 1));
        assertThrows(IllegalArgumentException.class, () -> config.withAnomaliesToFlag(0));
        assertThrows(IllegalArgumentException.class, () -> new GuardRule("r", "f", 0));
        assertThrows(IllegalArgumentException.class, () -> new GuardRule("r", " ", 1));
        assertThrows(IllegalArgumentException.class, () -> new GuardRule("r", "f", Double.POSITIVE_INFINITY));
    }

    @Test
    void guardRulesAreCopied() {
        List<GuardRule> rules = new ArrayList<>(GuardRule.defaults());
        EngineConfig config = EngineConfig.defaults().withGuardRules(rules);
        rules.clear();

        assertEquals(GuardRule.defaults().size(), config.guardRules().size());
    }
}
