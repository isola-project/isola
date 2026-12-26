// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class IsolaMetricsTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
    private static final String GROUP = "GET /accounts/{id}";
    private static final RequestEvent INCOMING = RequestEvent.incoming(NOW, "user:alice", "198.51.100.4", GROUP, "1001", 0);

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(IsolaAutoConfiguration.class, IsolaMetricsAutoConfiguration.class));

    @Test
    void countsAssessmentsAndRecordsScoresPerGroupModeAndVerdict() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        IsolaMetrics metrics = new IsolaMetrics(registry);

        metrics.onAssessment(INCOMING, new ThreatAssessment(0.2, new Verdict.Allow(), Mode.SHADOW, List.of()));
        metrics.onAssessment(INCOMING, new ThreatAssessment(0.4, new Verdict.Allow(), Mode.SHADOW, List.of()));
        metrics.onAssessment(INCOMING, new ThreatAssessment(0.9, new Verdict.Flag("x"), Mode.SHADOW, List.of()));

        assertThat(registry.get(IsolaMetrics.ASSESSMENTS)
                .tags(IsolaMetrics.TAG_ENDPOINT_GROUP, GROUP, IsolaMetrics.TAG_MODE, "shadow", IsolaMetrics.TAG_VERDICT, "allow")
                .counter().count()).isEqualTo(2.0);
        assertThat(registry.get(IsolaMetrics.ASSESSMENTS).tag(IsolaMetrics.TAG_VERDICT, "flag").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.get(IsolaMetrics.SCORE).tag(IsolaMetrics.TAG_ENDPOINT_GROUP, GROUP).summary().max())
                .isEqualTo(0.9);
    }

    @Test
    void tagsNeverCarryCallerData() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        new IsolaMetrics(registry)
                .onAssessment(INCOMING, new ThreatAssessment(0.2, new Verdict.Allow(), Mode.LEARNING, List.of()));

        assertThat(registry.getMeters()).allSatisfy(meter -> assertThat(meter.getId().getTags().toString())
                .doesNotContain("alice", "198.51.100.4", "1001"));
    }

    @Test
    void namesEveryVerdict() {
        assertThat(IsolaMetrics.verdictTag(new Verdict.Throttle(Duration.ofSeconds(1)))).isEqualTo("throttle");
        assertThat(IsolaMetrics.verdictTag(new Verdict.Block(429))).isEqualTo("block");
    }

    @Test
    void gaugesCountEndpointGroupsPerMode() {
        runner.withBean(MeterRegistry.class, SimpleMeterRegistry::new).run(context -> {
            DefaultIsolaEngine engine = context.getBean(DefaultIsolaEngine.class);
            engine.assess(INCOMING);
            engine.assess(RequestEvent.incoming(NOW, "user:bob", "198.51.100.5", "POST /login", null, 0));
            MeterRegistry registry = context.getBean(MeterRegistry.class);
            context.getBean("isolaModeGauges", MeterBinder.class).bindTo(registry);

            assertThat(registry.get(IsolaMetrics.MODE).tag(IsolaMetrics.TAG_MODE, "learning").gauge().value())
                    .isEqualTo(2.0);
            assertThat(registry.get(IsolaMetrics.MODE).tag(IsolaMetrics.TAG_MODE, "shadow").gauge().value())
                    .isEqualTo(0.0);
            assertThat(context).hasSingleBean(IsolaMetrics.class);
        });
    }

    @Test
    void isNotConfiguredWithoutARegistry() {
        runner.run(context -> {
            assertThat(context).doesNotHaveBean(IsolaMetrics.class);
            assertThat(context).doesNotHaveBean("isolaModeGauges");
        });
    }
}
