// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.github.isolaproject.core.engine.GroupStatus;
import io.github.isolaproject.core.feature.StandardFeatures;
import io.github.isolaproject.spring.boot.autoconfigure.IsolaEndpoint.EndpointGroupDescriptor;
import io.github.isolaproject.spring.boot.autoconfigure.IsolaEndpoint.IsolaDescriptor;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class IsolaEndpointTest {

    private static final String EXPOSE = "management.endpoints.web.exposure.include=isola";
    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(IsolaAutoConfiguration.class, IsolaEndpointAutoConfiguration.class));

    @Test
    void reportsEveryEndpointGroupWithoutCallerData() {
        runner.withPropertyValues(EXPOSE).run(context -> {
            DefaultIsolaEngine engine = context.getBean(DefaultIsolaEngine.class);
            RequestEvent incoming = RequestEvent.incoming(NOW, "user:alice", "198.51.100.4", "GET /accounts/{id}", "1001", 0);
            engine.assess(incoming);

            IsolaDescriptor descriptor = context.getBean(IsolaEndpoint.class).isola();

            assertThat(descriptor.features()).hasSize(StandardFeatures.all().stream()
                    .mapToInt(extractor -> extractor.featureNames().size()).sum());
            assertThat(descriptor.endpointGroups()).singleElement().satisfies(group -> {
                assertThat(group.endpointGroup()).isEqualTo("GET /accounts/{id}");
                assertThat(group.mode()).isEqualTo(Mode.LEARNING);
                assertThat(group.learningSince()).isEqualTo(NOW);
                assertThat(group.modelTrainedAt()).isNull();
                assertThat(group.flagThreshold()).isNull();
            });
            assertThat(descriptor.toString()).doesNotContain("alice", "198.51.100.4", "1001");
        });
    }

    @Test
    void isNotCreatedUnlessExposed() {
        runner.run(context -> assertThat(context).doesNotHaveBean(IsolaEndpoint.class));
    }

    @Test
    void isNotCreatedForACustomEngine() {
        runner.withPropertyValues(EXPOSE)
                .withBean(IsolaEngine.class, () -> IsolaAutoConfigurationTest.UserBeans.ENGINE)
                .run(context -> assertThat(context).doesNotHaveBean(IsolaEndpoint.class));
    }

    @Test
    void reportsAMissingThresholdAsNull() {
        EndpointGroupDescriptor descriptor = EndpointGroupDescriptor.of(
                new GroupStatus("g", Mode.SHADOW, 3, NOW, NOW, Double.NaN));

        assertThat(descriptor.flagThreshold()).isNull();
        assertThat(descriptor.modelTrainedAt()).isEqualTo(NOW);
    }
}
