// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.engine.EngineConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration under {@code isola.*}. Defaults match {@link EngineConfig#defaults()}.
 */
@ConfigurationProperties(prefix = IsolaProperties.PREFIX)
public class IsolaProperties {

    /** Property prefix. */
    public static final String PREFIX = "isola";

    /** Paths that are not assessed by default: actuator endpoints and the error page. */
    public static final List<String> DEFAULT_EXCLUDE_PATHS = List.of("/actuator/**", "/error");

    /** Whether Isola is active. */
    private boolean enabled = true;

    /**
     * Base64-encoded HMAC-SHA256 key (at least 32 bytes) for hashing identities and client IPs.
     * When unset, a random key is generated per process, which is fine for in-memory state.
     */
    private String identityKey;

    /**
     * Path patterns, relative to the context path, that Isola does not assess, for example
     * {@code /health/**}. Replaces the default list.
     */
    private List<String> excludePaths = new ArrayList<>(DEFAULT_EXCLUDE_PATHS);

    /** How long an idle caller's history is kept. */
    private Duration identityTtl = EngineConfig.DEFAULT_IDENTITY_TTL;

    private final Identity identity = new Identity();

    private final Learning learning = new Learning();

    private final Detection detection = new Detection();

    private final Limits limits = new Limits();

    /**
     * Builds the engine configuration from these properties.
     *
     * @return the engine configuration
     * @throws IllegalArgumentException if a value is out of range
     */
    public EngineConfig toEngineConfig() {
        EngineConfig defaults = EngineConfig.defaults();
        return new EngineConfig(learning.minDuration, learning.minSamples, defaults.trainingSampleCapacity(),
                defaults.forest(), detection.flagQuantile, detection.calibrationScores, detection.retrainInterval,
                identityTtl, limits.maxIdentities, limits.maxEndpointGroups, defaults.guardRules(),
                detection.anomaliesToFlag);
    }

    /**
     * Decodes {@link #getIdentityKey()}.
     *
     * @return the key bytes, or {@code null} when no key is configured
     * @throws IllegalArgumentException if the key is not valid Base64
     */
    public byte[] identityKeyBytes() {
        if (identityKey == null || identityKey.isBlank()) {
            return null;
        }
        return Base64.getDecoder().decode(identityKey.strip());
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getIdentityKey() {
        return identityKey;
    }

    public void setIdentityKey(String identityKey) {
        this.identityKey = identityKey;
    }

    public List<String> getExcludePaths() {
        return excludePaths;
    }

    public void setExcludePaths(List<String> excludePaths) {
        this.excludePaths = excludePaths;
    }

    public Duration getIdentityTtl() {
        return identityTtl;
    }

    public void setIdentityTtl(Duration identityTtl) {
        this.identityTtl = identityTtl;
    }

    public Identity getIdentity() {
        return identity;
    }

    public Learning getLearning() {
        return learning;
    }

    public Detection getDetection() {
        return detection;
    }

    public Limits getLimits() {
        return limits;
    }

    /** How callers are identified. */
    public static class Identity {

        /**
         * Reverse proxies (IP literals or CIDR ranges) whose {@code X-Forwarded-For} header is
         * trusted. Empty by default: the direct peer is the client.
         */
        private List<String> trustedProxies = new ArrayList<>();

        /**
         * Header that carries an API key, for example {@code X-API-Key}. Used as the identity
         * when there is no authenticated principal. Unset by default.
         */
        private String apiKeyHeader;

        public String getApiKeyHeader() {
            return apiKeyHeader;
        }

        public void setApiKeyHeader(String apiKeyHeader) {
            this.apiKeyHeader = apiKeyHeader;
        }

        public List<String> getTrustedProxies() {
            return trustedProxies;
        }

        public void setTrustedProxies(List<String> trustedProxies) {
            this.trustedProxies = trustedProxies;
        }
    }

    /** Gates that end the learning mode of an endpoint group; both must pass. */
    public static class Learning {

        /** Minimum time an endpoint group spends learning. */
        private Duration minDuration = EngineConfig.DEFAULT_MIN_LEARNING_DURATION;

        /** Minimum number of normal requests an endpoint group learns from. */
        private long minSamples = EngineConfig.DEFAULT_MIN_LEARNING_SAMPLES;

        public Duration getMinDuration() {
            return minDuration;
        }

        public void setMinDuration(Duration minDuration) {
            this.minDuration = minDuration;
        }

        public long getMinSamples() {
            return minSamples;
        }

        public void setMinSamples(long minSamples) {
            this.minSamples = minSamples;
        }
    }

    /** Shadow-mode calibration and retraining. */
    public static class Detection {

        /** Quantile of shadow-mode scores used as the flag threshold. */
        private double flagQuantile = EngineConfig.DEFAULT_FLAG_QUANTILE;

        /** Number of shadow-mode scores collected before the threshold is set. */
        private int calibrationScores = EngineConfig.DEFAULT_CALIBRATION_SCORES;

        /** How often each endpoint group's model is retrained. */
        private Duration retrainInterval = EngineConfig.DEFAULT_RETRAIN_INTERVAL;

        /** Requests of one caller the model must score above the threshold within 10 minutes to flag. */
        private int anomaliesToFlag = EngineConfig.DEFAULT_ANOMALIES_TO_FLAG;

        public double getFlagQuantile() {
            return flagQuantile;
        }

        public void setFlagQuantile(double flagQuantile) {
            this.flagQuantile = flagQuantile;
        }

        public int getCalibrationScores() {
            return calibrationScores;
        }

        public void setCalibrationScores(int calibrationScores) {
            this.calibrationScores = calibrationScores;
        }

        public Duration getRetrainInterval() {
            return retrainInterval;
        }

        public void setRetrainInterval(Duration retrainInterval) {
            this.retrainInterval = retrainInterval;
        }

        public int getAnomaliesToFlag() {
            return anomaliesToFlag;
        }

        public void setAnomaliesToFlag(int anomaliesToFlag) {
            this.anomaliesToFlag = anomaliesToFlag;
        }
    }

    /** Bounds on in-memory state. */
    public static class Limits {

        /** Maximum number of callers tracked; further callers share one overflow window. */
        private int maxIdentities = EngineConfig.DEFAULT_MAX_IDENTITIES;

        /** Maximum number of endpoint groups; further groups share one overflow group. */
        private int maxEndpointGroups = EngineConfig.DEFAULT_MAX_ENDPOINT_GROUPS;

        public int getMaxIdentities() {
            return maxIdentities;
        }

        public void setMaxIdentities(int maxIdentities) {
            this.maxIdentities = maxIdentities;
        }

        public int getMaxEndpointGroups() {
            return maxEndpointGroups;
        }

        public void setMaxEndpointGroups(int maxEndpointGroups) {
            this.maxEndpointGroups = maxEndpointGroups;
        }
    }
}
