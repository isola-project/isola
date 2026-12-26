// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import org.springframework.boot.actuate.autoconfigure.endpoint.condition.ConditionalOnAvailableEndpoint;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Auto-configures the {@link IsolaEndpoint} when the actuator is present. Like every actuator
 * endpoint it must also be exposed, for example with
 * {@code management.endpoints.web.exposure.include=health,isola}.
 */
@AutoConfiguration(after = IsolaAutoConfiguration.class)
@ConditionalOnClass(Endpoint.class)
@ConditionalOnAvailableEndpoint(IsolaEndpoint.class)
public class IsolaEndpointAutoConfiguration {

    @Bean
    @ConditionalOnBean(DefaultIsolaEngine.class)
    @ConditionalOnMissingBean
    IsolaEndpoint isolaEndpoint(DefaultIsolaEngine engine) {
        return new IsolaEndpoint(engine);
    }
}
