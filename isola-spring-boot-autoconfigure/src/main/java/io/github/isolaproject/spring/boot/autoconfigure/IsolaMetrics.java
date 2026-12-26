// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.Locale;
import java.util.Objects;

/**
 * Micrometer metrics. Tags carry endpoint groups (route patterns), modes and verdicts only;
 * never identities, IPs or object IDs.
 *
 * <ul>
 *   <li>{@code isola.assessments}: counter of assessed requests, tagged {@code endpoint.group},
 *       {@code mode} and {@code verdict}</li>
 *   <li>{@code isola.score}: distribution of scores, tagged {@code endpoint.group} and
 *       {@code mode}</li>
 *   <li>{@code isola.mode}: gauge of the number of endpoint groups in each {@code mode}
 *       (only with {@link DefaultIsolaEngine})</li>
 * </ul>
 */
public final class IsolaMetrics implements AssessmentListener {

    /** Counter of assessed requests. */
    public static final String ASSESSMENTS = "isola.assessments";

    /** Distribution of anomaly scores. */
    public static final String SCORE = "isola.score";

    /** Number of endpoint groups per mode. */
    public static final String MODE = "isola.mode";

    /** Tag with the endpoint group. */
    public static final String TAG_ENDPOINT_GROUP = "endpoint.group";

    /** Tag with the mode. */
    public static final String TAG_MODE = "mode";

    /** Tag with the verdict. */
    public static final String TAG_VERDICT = "verdict";

    private final MeterRegistry registry;

    /**
     * Creates the listener.
     *
     * @param registry where meters are registered
     */
    public IsolaMetrics(MeterRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    @Override
    public void onAssessment(RequestEvent incoming, ThreatAssessment assessment) {
        String group = incoming.endpointGroup();
        String mode = tagValue(assessment.mode());
        Counter.builder(ASSESSMENTS)
                .description("Requests assessed by Isola")
                .tag(TAG_ENDPOINT_GROUP, group)
                .tag(TAG_MODE, mode)
                .tag(TAG_VERDICT, verdictTag(assessment.verdict()))
                .register(registry)
                .increment();
        DistributionSummary.builder(SCORE)
                .description("Isola anomaly scores, 0 (normal) to 1 (anomalous)")
                .tag(TAG_ENDPOINT_GROUP, group)
                .tag(TAG_MODE, mode)
                .register(registry)
                .record(assessment.score());
    }

    /**
     * Gauges of the number of endpoint groups in each mode.
     *
     * @param engine the engine to report on
     * @return a binder that registers one gauge per mode
     */
    public static MeterBinder modeGauges(DefaultIsolaEngine engine) {
        Objects.requireNonNull(engine, "engine");
        return registry -> {
            for (Mode mode : Mode.values()) {
                Gauge.builder(MODE, engine, e -> countGroups(e, mode))
                        .description("Isola endpoint groups in each mode")
                        .tag(TAG_MODE, tagValue(mode))
                        .register(registry);
            }
        };
    }

    private static double countGroups(DefaultIsolaEngine engine, Mode mode) {
        return engine.status().stream().filter(status -> status.mode() == mode).count();
    }

    static String verdictTag(Verdict verdict) {
        return switch (verdict) {
            case Verdict.Allow allow -> "allow";
            case Verdict.Flag flag -> "flag";
            case Verdict.Throttle throttle -> "throttle";
            case Verdict.Block block -> "block";
        };
    }

    private static String tagValue(Mode mode) {
        return mode.name().toLowerCase(Locale.ROOT);
    }
}
