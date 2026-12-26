// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import io.github.isolaproject.core.Contribution;
import io.github.isolaproject.core.FeatureContext;
import io.github.isolaproject.core.FeatureExtractor;
import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import io.github.isolaproject.core.feature.StandardFeatures;
import io.github.isolaproject.core.forest.IsolationForest;
import io.github.isolaproject.core.window.CounterSpec;
import io.github.isolaproject.core.window.IdentityWindow;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The v0.1 engine: per endpoint group, it learns, then scores in shadow mode with an Isolation
 * Forest; guard rules flag blatant abuse in every mode. It allows or flags but never throttles or
 * blocks (enforce mode comes in v0.2).
 *
 * <p>Per request: the features are computed from the caller's history, the guard rules and the
 * model score them, and the final score is the higher of the two. Requests that are not flagged
 * join the endpoint group's training sample. Training runs on the training executor, never on the
 * request thread.
 *
 * <p>Identities and client IPs are keyed by HMAC-SHA256; idle ones are forgotten after the
 * configured TTL. Any internal error allows the request (fail open) and is logged.
 */
public final class DefaultIsolaEngine implements IsolaEngine {

    /** Most contributions reported per assessment. */
    public static final int TOP_REASONS = 3;

    /** Score of a request that a guard rule flagged. */
    public static final double GUARD_SCORE = 1.0;

    /** Name of the endpoint group shared by groups beyond {@link EngineConfig#maxEndpointGroups()}. */
    public static final String OVERFLOW_GROUP = "(other endpoint groups)";

    /** How often idle identity windows are swept. */
    static final Duration SWEEP_INTERVAL = Duration.ofMinutes(1);

    private static final Logger LOG = LogManager.getLogger(DefaultIsolaEngine.class);

    private static final String IDENTITY_KIND = "identity";
    private static final String CLIENT_IP_KIND = "ip";
    private static final Verdict ALLOW = new Verdict.Allow();
    private static final double SCORE_FLOOR = 0.0;

    /** One-minute buckets for the anomaly count. */
    private static final int ANOMALY_BUCKETS = 10;

    /** Per-caller count of requests the model scored above the threshold. */
    private static final CounterSpec MODEL_ANOMALIES =
            new CounterSpec("engine.modelAnomalies", EngineConfig.ANOMALY_WINDOW, ANOMALY_BUCKETS);

    private final EngineConfig config;
    private final List<FeatureExtractor> extractors;
    private final List<String> featureNames;
    private final int[] guardFeatureIndexes;
    private final Executor trainingExecutor;
    private final IdentityKeys keys;
    private final ConcurrentMap<String, IdentityWindow> windows = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, EndpointGroupState> groups = new ConcurrentHashMap<>();
    private final IdentityWindow overflowWindow = new IdentityWindow(Instant.EPOCH);
    private final AtomicLong lastSweepMillis = new AtomicLong();
    private final AtomicBoolean identityLimitLogged = new AtomicBoolean();
    private final AtomicBoolean groupLimitLogged = new AtomicBoolean();

    private DefaultIsolaEngine(Builder builder) {
        config = builder.config;
        extractors = List.copyOf(builder.extractors);
        List<String> names = new ArrayList<>();
        for (FeatureExtractor extractor : extractors) {
            names.addAll(extractor.featureNames());
        }
        featureNames = List.copyOf(names);
        if (featureNames.isEmpty()) {
            throw new IllegalArgumentException("at least one feature is required");
        }
        guardFeatureIndexes = new int[config.guardRules().size()];
        for (int i = 0; i < guardFeatureIndexes.length; i++) {
            GuardRule rule = config.guardRules().get(i);
            guardFeatureIndexes[i] = featureNames.indexOf(rule.feature());
            if (guardFeatureIndexes[i] < 0) {
                throw new IllegalArgumentException(
                        "guard rule " + rule.name() + " checks unknown feature " + rule.feature());
            }
        }
        trainingExecutor = builder.trainingExecutor;
        keys = new IdentityKeys(builder.identityKey == null ? IdentityKeys.randomKey() : builder.identityKey);
    }

    /**
     * Starts building an engine with the default configuration and the standard features.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    @Override
    public ThreatAssessment assess(RequestEvent incoming) {
        Objects.requireNonNull(incoming, "incoming");
        try {
            return assessOrThrow(incoming);
        } catch (RuntimeException e) {
            LOG.warn("Assessment failed; allowing the request: endpointGroup={}", incoming.endpointGroup(), e);
            return failOpen(incoming);
        }
    }

    @Override
    public void observe(RequestEvent completed) {
        Objects.requireNonNull(completed, "completed");
        try {
            EndpointGroupState group = group(completed.endpointGroup(), completed.timestamp());
            FeatureContext context = context(completed, group);
            for (FeatureExtractor extractor : extractors) {
                extractor.observe(completed, context);
            }
            sweepIfDue(completed.timestamp());
        } catch (RuntimeException e) {
            LOG.warn("Observation failed; ignoring it: endpointGroup={}", completed.endpointGroup(), e);
        }
    }

    /**
     * Readiness of every endpoint group, ordered by name.
     *
     * @return one status per group
     */
    public List<GroupStatus> status() {
        List<GroupStatus> statuses = new ArrayList<>();
        for (EndpointGroupState group : groups.values()) {
            statuses.add(group.status());
        }
        statuses.sort(Comparator.comparing(GroupStatus::endpointGroup));
        return statuses;
    }

    /**
     * Names of the features in vector order.
     *
     * @return the feature names
     */
    public List<String> featureNames() {
        return featureNames;
    }

    /** Number of identity and client-IP windows currently tracked. */
    int trackedWindows() {
        return windows.size();
    }

    private ThreatAssessment assessOrThrow(RequestEvent incoming) {
        Instant now = incoming.timestamp();
        EndpointGroupState group = group(incoming.endpointGroup(), now);
        FeatureContext context = context(incoming, group);
        double[] features = extract(incoming, context);
        int firedRule = firstFiredGuardRule(features);
        // A flagged caller's session stays out of training and calibration, so attacks that
        // run on are not learned as normal.
        boolean flaggedSession = context.identity().flaggedWithin(now, config.identityTtl());

        EndpointGroupState.Model model = group.model();
        double modelScore = SCORE_FLOOR;
        List<Contribution> reasons = List.of();
        boolean modelFlags = false;
        int extremeFeature = -1;
        if (model != null) {
            modelScore = model.forest().score(features);
            extremeFeature = firedRule < 0 ? model.baseline().firstExtreme(features) : -1;
            if (firedRule < 0 && extremeFeature < 0 && !flaggedSession) {
                group.recordShadowScore(modelScore);
            }
            modelFlags = model.flags(modelScore);
            reasons = model.baseline().explain(features, TOP_REASONS);
        }

        Verdict verdict;
        double score = modelScore;
        if (firedRule >= 0) {
            score = Math.max(GUARD_SCORE, modelScore);
            verdict = new Verdict.Flag(describeGuard(firedRule, features));
        } else if (extremeFeature >= 0) {
            score = Math.max(GUARD_SCORE, modelScore);
            verdict = new Verdict.Flag(describeExtreme(model.baseline(), extremeFeature, features));
        } else if (modelFlags && anomalies(context, now) >= config.anomaliesToFlag()) {
            verdict = new Verdict.Flag(describeModel(modelScore, model.threshold(), reasons));
        } else if (modelFlags) {
            // Anomalous but not yet flagged: allowed, and kept out of the training sample.
            verdict = ALLOW;
        } else {
            verdict = ALLOW;
            if (!flaggedSession) {
                group.recordNormal(features);
            }
        }
        if (verdict != ALLOW) {
            context.identity().markFlagged(now);
        }
        scheduleTrainingIfDue(group, now);
        return new ThreatAssessment(score, verdict, EndpointGroupState.modeOf(model), reasons);
    }

    private double[] extract(RequestEvent incoming, FeatureContext context) {
        double[] vector = new double[featureNames.size()];
        int offset = 0;
        for (FeatureExtractor extractor : extractors) {
            double[] values = extractor.extract(incoming, context);
            int expected = extractor.featureNames().size();
            if (values.length != expected) {
                throw new IllegalStateException(extractor.getClass().getName() + " returned " + values.length
                        + " values for " + expected + " features");
            }
            System.arraycopy(values, 0, vector, offset, values.length);
            offset += values.length;
        }
        return vector;
    }

    /** Counts this model anomaly for the caller and returns the count within the window. */
    private static long anomalies(FeatureContext context, Instant now) {
        context.identity().add(MODEL_ANOMALIES, now, 1);
        return context.identity().sum(MODEL_ANOMALIES, now);
    }

    private int firstFiredGuardRule(double[] features) {
        for (int i = 0; i < guardFeatureIndexes.length; i++) {
            if (config.guardRules().get(i).firesOn(features[guardFeatureIndexes[i]])) {
                return i;
            }
        }
        return -1;
    }

    private String describeGuard(int ruleIndex, double[] features) {
        GuardRule rule = config.guardRules().get(ruleIndex);
        return String.format(Locale.ROOT, "guard rule %s: %s = %s (limit %s)", rule.name(), rule.feature(),
                format(features[guardFeatureIndexes[ruleIndex]]), format(rule.limit()));
    }

    private String describeExtreme(FeatureBaseline baseline, int feature, double[] features) {
        return String.format(Locale.ROOT, "deviation rule: %s = %s (baseline median %s, training max %s)",
                featureNames.get(feature), format(features[feature]), format(baseline.median(feature)),
                format(baseline.max(feature)));
    }

    private static String describeModel(double score, double threshold, List<Contribution> reasons) {
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT,
                "anomaly score %.3f (threshold %.3f)", score, threshold));
        for (Contribution reason : reasons) {
            text.append("; ").append(reason.feature()).append(" = ").append(format(reason.observed()))
                    .append(" (baseline median ").append(format(reason.baselineMedian())).append(')');
        }
        return text.toString();
    }

    private static String format(double value) {
        if (value == Math.rint(value) && Math.abs(value) < Long.MAX_VALUE) {
            return Long.toString((long) value);
        }
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private void scheduleTrainingIfDue(EndpointGroupState group, Instant now) {
        List<double[]> sample = group.claimTrainingSample(now);
        if (sample == null) {
            return;
        }
        try {
            trainingExecutor.execute(() -> train(group, sample, now));
        } catch (RejectedExecutionException e) {
            LOG.warn("Training executor rejected a training run: endpointGroup={}", group.name(), e);
            group.trainingFailed(now);
        }
    }

    private void train(EndpointGroupState group, List<double[]> sample, Instant now) {
        try {
            IsolationForest forest = IsolationForest.fit(sample, config.forest());
            FeatureBaseline baseline = FeatureBaseline.fit(featureNames, sample);
            group.publish(forest, baseline, now, sample.size());
        } catch (RuntimeException e) {
            LOG.warn("Training failed; staying on the current model: endpointGroup={}", group.name(), e);
            group.trainingFailed(now);
        }
    }

    private FeatureContext context(RequestEvent event, EndpointGroupState group) {
        IdentityWindow clientIp = window(keys.of(CLIENT_IP_KIND, event.clientIp()), event.timestamp());
        IdentityWindow identity = event.identity().equals(event.clientIp())
                ? clientIp
                : window(keys.of(IDENTITY_KIND, event.identity()), event.timestamp());
        return new FeatureContext(identity, clientIp, group.stats());
    }

    private IdentityWindow window(String key, Instant at) {
        IdentityWindow existing = windows.get(key);
        if (existing != null) {
            return existing;
        }
        if (windows.size() >= config.maxIdentities()) {
            if (identityLimitLogged.compareAndSet(false, true)) {
                LOG.warn("Identity limit reached; new identities share one window until idle ones expire: limit={}",
                        config.maxIdentities());
            }
            return overflowWindow;
        }
        return windows.computeIfAbsent(key, k -> new IdentityWindow(at));
    }

    private EndpointGroupState group(String name, Instant at) {
        EndpointGroupState existing = groups.get(name);
        if (existing != null) {
            return existing;
        }
        String effectiveName = name;
        if (groups.size() >= config.maxEndpointGroups()) {
            if (groupLimitLogged.compareAndSet(false, true)) {
                LOG.warn("Endpoint group limit reached; further groups share {}: limit={}",
                        OVERFLOW_GROUP, config.maxEndpointGroups());
            }
            effectiveName = OVERFLOW_GROUP;
        }
        return groups.computeIfAbsent(effectiveName, n -> new EndpointGroupState(n, config, at));
    }

    private void sweepIfDue(Instant now) {
        long nowMillis = now.toEpochMilli();
        long last = lastSweepMillis.get();
        if (nowMillis - last >= SWEEP_INTERVAL.toMillis() && lastSweepMillis.compareAndSet(last, nowMillis)) {
            windows.values().removeIf(window -> window.isIdle(now, config.identityTtl()));
        }
    }

    private ThreatAssessment failOpen(RequestEvent incoming) {
        EndpointGroupState group = groups.get(incoming.endpointGroup());
        EndpointGroupState.Model model = group == null ? null : group.model();
        return new ThreatAssessment(SCORE_FLOOR, ALLOW, EndpointGroupState.modeOf(model), List.of());
    }

    /** Builds a {@link DefaultIsolaEngine}. */
    public static final class Builder {

        private EngineConfig config = EngineConfig.defaults();
        private List<FeatureExtractor> extractors = StandardFeatures.all();
        private Executor trainingExecutor = task -> Thread.ofVirtual().name("isola-training").start(task);
        private byte[] identityKey;

        private Builder() {
        }

        /**
         * Sets the configuration.
         *
         * @param engineConfig the configuration
         * @return this builder
         */
        public Builder config(EngineConfig engineConfig) {
            config = Objects.requireNonNull(engineConfig, "engineConfig");
            return this;
        }

        /**
         * Sets the feature extractors; their feature names, concatenated, are the vector layout.
         *
         * @param featureExtractors the extractors
         * @return this builder
         */
        public Builder extractors(List<FeatureExtractor> featureExtractors) {
            extractors = List.copyOf(featureExtractors);
            return this;
        }

        /**
         * Sets where training runs; by default a new virtual thread per run.
         *
         * @param executor the executor
         * @return this builder
         */
        public Builder trainingExecutor(Executor executor) {
            trainingExecutor = Objects.requireNonNull(executor, "executor");
            return this;
        }

        /**
         * Sets the HMAC key for identities and client IPs; by default a random key per process.
         * Instances that share state must share the key.
         *
         * @param key at least 32 bytes
         * @return this builder
         */
        public Builder identityKey(byte[] key) {
            Objects.requireNonNull(key, "key");
            if (key.length < IdentityKeys.MIN_KEY_BYTES) {
                throw new IllegalArgumentException(
                        "key must be at least " + IdentityKeys.MIN_KEY_BYTES + " bytes: " + key.length);
            }
            identityKey = key.clone();
            return this;
        }

        /**
         * Builds the engine.
         *
         * @return a new engine
         */
        public DefaultIsolaEngine build() {
            return new DefaultIsolaEngine(this);
        }
    }
}
