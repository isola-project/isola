// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import io.github.isolaproject.core.forest.IsolationForestConfig;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Settings of {@link DefaultIsolaEngine}.
 *
 * @param minLearningDuration    an endpoint group learns at least this long
 * @param minLearningSamples     and records at least this many requests before shadow mode
 * @param trainingSampleCapacity requests kept per endpoint group for training (uniform sample)
 * @param forest                 Isolation Forest parameters
 * @param flagQuantile           share of shadow scores below the flag threshold, for example 0.999
 * @param calibrationScores      shadow scores collected before the threshold is set
 * @param retrainInterval        how often a model is rebuilt from recent unflagged traffic
 * @param identityTtl            idle identities and client IPs are forgotten after this long
 * @param maxIdentities          most identity and client-IP windows tracked at once
 * @param maxEndpointGroups      most endpoint groups tracked; further groups share one
 * @param guardRules             fixed limits that flag regardless of the model
 */
public record EngineConfig(
        Duration minLearningDuration,
        long minLearningSamples,
        int trainingSampleCapacity,
        IsolationForestConfig forest,
        double flagQuantile,
        int calibrationScores,
        Duration retrainInterval,
        Duration identityTtl,
        int maxIdentities,
        int maxEndpointGroups,
        List<GuardRule> guardRules,
        int anomaliesToFlag) {

    /** Learning lasts at least a week, so weekly patterns are seen. */
    public static final Duration DEFAULT_MIN_LEARNING_DURATION = Duration.ofDays(7);

    /** And sees at least this many requests per endpoint group. */
    public static final long DEFAULT_MIN_LEARNING_SAMPLES = 5_000;

    /** 2,048 vectors of 12 features: about 230 KB per endpoint group. */
    public static final int DEFAULT_TRAINING_SAMPLE_CAPACITY = 2_048;

    /** About 1 request in 1,000 is flagged. */
    public static final double DEFAULT_FLAG_QUANTILE = 0.999;

    /** Enough scores to place the 99.9th percentile. */
    public static final int DEFAULT_CALIBRATION_SCORES = 5_000;

    /** Daily retraining. */
    public static final Duration DEFAULT_RETRAIN_INTERVAL = Duration.ofHours(24);

    /** Three times the longest feature window (10 minutes). */
    public static final Duration DEFAULT_IDENTITY_TTL = Duration.ofMinutes(30);

    /** Bounds memory under traffic from many rotating identities or IPs. */
    public static final int DEFAULT_MAX_IDENTITIES = 100_000;

    /** Bounds memory if route patterns are not normalized. */
    public static final int DEFAULT_MAX_ENDPOINT_GROUPS = 256;

    /**
     * Model anomalies a caller needs within {@link #ANOMALY_WINDOW} before they are flagged: a
     * per-request flag rate of 0.1% would otherwise flag about one session in a hundred.
     */
    public static final int DEFAULT_ANOMALIES_TO_FLAG = 5;

    /** The window over which model anomalies are counted, like the longest feature window. */
    public static final Duration ANOMALY_WINDOW = Duration.ofMinutes(10);

    public EngineConfig {
        requirePositive("minLearningDuration", minLearningDuration);
        if (minLearningSamples < 1) {
            throw new IllegalArgumentException("minLearningSamples must be at least 1: " + minLearningSamples);
        }
        Objects.requireNonNull(forest, "forest");
        if (trainingSampleCapacity < forest.sampleSize()) {
            throw new IllegalArgumentException("trainingSampleCapacity must be at least the forest sample size "
                    + forest.sampleSize() + ": " + trainingSampleCapacity);
        }
        if (!(flagQuantile > 0.0 && flagQuantile < 1.0)) {
            throw new IllegalArgumentException("flagQuantile must be between 0 and 1: " + flagQuantile);
        }
        if (calibrationScores < 1) {
            throw new IllegalArgumentException("calibrationScores must be at least 1: " + calibrationScores);
        }
        requirePositive("retrainInterval", retrainInterval);
        requirePositive("identityTtl", identityTtl);
        if (maxIdentities < 1 || maxEndpointGroups < 1) {
            throw new IllegalArgumentException("maxIdentities and maxEndpointGroups must be at least 1");
        }
        guardRules = List.copyOf(Objects.requireNonNull(guardRules, "guardRules"));
        if (anomaliesToFlag < 1) {
            throw new IllegalArgumentException("anomaliesToFlag must be at least 1: " + anomaliesToFlag);
        }
    }

    /**
     * The documented defaults.
     *
     * @return the default configuration
     */
    public static EngineConfig defaults() {
        return new EngineConfig(DEFAULT_MIN_LEARNING_DURATION, DEFAULT_MIN_LEARNING_SAMPLES,
                DEFAULT_TRAINING_SAMPLE_CAPACITY, IsolationForestConfig.defaults(), DEFAULT_FLAG_QUANTILE,
                DEFAULT_CALIBRATION_SCORES, DEFAULT_RETRAIN_INTERVAL, DEFAULT_IDENTITY_TTL,
                DEFAULT_MAX_IDENTITIES, DEFAULT_MAX_ENDPOINT_GROUPS, GuardRule.defaults(),
                DEFAULT_ANOMALIES_TO_FLAG);
    }

    /**
     * Returns a copy with other learning gates.
     *
     * @param duration minimum learning duration
     * @param samples  minimum learning samples
     * @return a new configuration
     */
    public EngineConfig withLearningGates(Duration duration, long samples) {
        return new EngineConfig(duration, samples, trainingSampleCapacity, forest, flagQuantile,
                calibrationScores, retrainInterval, identityTtl, maxIdentities, maxEndpointGroups, guardRules,
                anomaliesToFlag);
    }

    /**
     * Returns a copy with another number of calibration scores.
     *
     * @param scores shadow scores collected before the threshold is set
     * @return a new configuration
     */
    public EngineConfig withCalibrationScores(int scores) {
        return new EngineConfig(minLearningDuration, minLearningSamples, trainingSampleCapacity, forest,
                flagQuantile, scores, retrainInterval, identityTtl, maxIdentities, maxEndpointGroups, guardRules,
                anomaliesToFlag);
    }

    /**
     * Returns a copy with another retrain interval.
     *
     * @param interval how often models are rebuilt
     * @return a new configuration
     */
    public EngineConfig withRetrainInterval(Duration interval) {
        return new EngineConfig(minLearningDuration, minLearningSamples, trainingSampleCapacity, forest,
                flagQuantile, calibrationScores, interval, identityTtl, maxIdentities, maxEndpointGroups, guardRules,
                anomaliesToFlag);
    }

    /**
     * Returns a copy with other limits on tracked state.
     *
     * @param identities most identity and client-IP windows
     * @param groups     most endpoint groups
     * @return a new configuration
     */
    public EngineConfig withLimits(int identities, int groups) {
        return new EngineConfig(minLearningDuration, minLearningSamples, trainingSampleCapacity, forest,
                flagQuantile, calibrationScores, retrainInterval, identityTtl, identities, groups, guardRules, anomaliesToFlag);
    }

    /**
     * Returns a copy with other guard rules.
     *
     * @param rules the rules; empty disables them
     * @return a new configuration
     */
    public EngineConfig withGuardRules(List<GuardRule> rules) {
        return new EngineConfig(minLearningDuration, minLearningSamples, trainingSampleCapacity, forest,
                flagQuantile, calibrationScores, retrainInterval, identityTtl, maxIdentities, maxEndpointGroups, rules,
                anomaliesToFlag);
    }

    /**
     * Returns a copy that flags a caller after another number of model anomalies.
     *
     * @param anomalies anomalous requests within {@link #ANOMALY_WINDOW}; 1 flags every one
     * @return a new configuration
     */
    public EngineConfig withAnomaliesToFlag(int anomalies) {
        return new EngineConfig(minLearningDuration, minLearningSamples, trainingSampleCapacity, forest,
                flagQuantile, calibrationScores, retrainInterval, identityTtl, maxIdentities, maxEndpointGroups,
                guardRules, anomalies);
    }

    private static void requirePositive(String name, Duration value) {
        Objects.requireNonNull(value, name);
        if (value.isNegative() || value.isZero()) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }
}
