// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.engine.EngineConfig;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class IsolaPropertiesTest {

    private static IsolaProperties bind(Map<String, String> values) {
        Binder binder = new Binder(new MapConfigurationPropertySource(values));
        return binder.bind(IsolaProperties.PREFIX, IsolaProperties.class).orElseGet(IsolaProperties::new);
    }

    @Test
    void defaultsMatchTheEngineDefaults() {
        IsolaProperties properties = bind(Map.of());

        assertTrue(properties.isEnabled());
        assertNull(properties.identityKeyBytes());
        assertEquals(EngineConfig.defaults(), properties.toEngineConfig());
    }

    @Test
    void bindsEveryEngineSetting() {
        IsolaProperties properties = bind(Map.of(
                "isola.identity-ttl", "10m",
                "isola.learning.min-duration", "2h",
                "isola.learning.min-samples", "300",
                "isola.detection.flag-quantile", "0.99",
                "isola.detection.calibration-scores", "400",
                "isola.detection.retrain-interval", "6h",
                "isola.detection.anomalies-to-flag", "2",
                "isola.limits.max-identities", "50",
                "isola.limits.max-endpoint-groups", "8"));

        EngineConfig config = properties.toEngineConfig();

        assertEquals(Duration.ofMinutes(10), config.identityTtl());
        assertEquals(Duration.ofHours(2), config.minLearningDuration());
        assertEquals(300, config.minLearningSamples());
        assertEquals(0.99, config.flagQuantile());
        assertEquals(400, config.calibrationScores());
        assertEquals(Duration.ofHours(6), config.retrainInterval());
        assertEquals(2, config.anomaliesToFlag());
        assertEquals(50, config.maxIdentities());
        assertEquals(8, config.maxEndpointGroups());
    }

    @Test
    void decodesTheIdentityKey() {
        byte[] key = new byte[32];
        key[0] = 7;
        IsolaProperties properties = bind(Map.of("isola.identity-key", Base64.getEncoder().encodeToString(key)));

        assertArrayEquals(key, properties.identityKeyBytes());
    }

    @Test
    void rejectsOutOfRangeValues() {
        IsolaProperties properties = bind(Map.of("isola.detection.flag-quantile", "1.5"));

        assertThrows(IllegalArgumentException.class, properties::toEngineConfig);
    }
}
