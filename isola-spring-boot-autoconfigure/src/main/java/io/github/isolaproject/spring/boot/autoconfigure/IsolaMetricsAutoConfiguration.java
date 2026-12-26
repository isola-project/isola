// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/** Auto-configures {@link IsolaMetrics} when Micrometer and a {@link MeterRegistry} are present. */
@AutoConfiguration(after = IsolaAutoConfiguration.class,
        afterName = "org.springframework.boot.micrometer.metrics.autoconfigure.CompositeMeterRegistryAutoConfiguration")
@ConditionalOnClass(MeterRegistry.class)
@ConditionalOnBean({MeterRegistry.class, IsolaEngine.class})
public class IsolaMetricsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    IsolaMetrics isolaMetrics(MeterRegistry registry) {
        return new IsolaMetrics(registry);
    }

    @Bean
    @ConditionalOnBean(DefaultIsolaEngine.class)
    MeterBinder isolaModeGauges(DefaultIsolaEngine engine) {
        return IsolaMetrics.modeGauges(engine);
    }
}
