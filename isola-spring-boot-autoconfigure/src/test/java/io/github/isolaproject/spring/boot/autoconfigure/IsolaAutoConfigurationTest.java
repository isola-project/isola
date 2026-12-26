// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import jakarta.servlet.Filter;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.event.AbstractAuthenticationEvent;

class IsolaAutoConfigurationTest {

    private static final String SHORT_KEY = "AAEC"; // 3 bytes, below the 32-byte minimum

    private final WebApplicationContextRunner web = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(IsolaAutoConfiguration.class));

    private final ApplicationContextRunner nonWeb = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(IsolaAutoConfiguration.class));

    @Test
    void registersTheEngineAndTheFilterInAServletApplication() {
        web.run(context -> {
            assertThat(context).hasSingleBean(DefaultIsolaEngine.class);
            assertThat(context).hasSingleBean(IdentityResolver.class);
            FilterRegistrationBean<?> registration = filterRegistration(context.getBean(IsolaAutoConfiguration.FILTER_NAME));
            assertThat(registration.getFilter()).isInstanceOf(IsolaFilter.class);
            assertThat(registration.getOrder()).isEqualTo(IsolaAutoConfiguration.FILTER_ORDER);
        });
    }

    @Test
    void capturesSpringSecurityLoginsWhenSpringSecurityIsPresent() {
        web.run(context -> {
            assertThat(context).hasSingleBean(SecurityLoginListener.class);
            FilterRegistrationBean<?> registration =
                    filterRegistration(context.getBean(IsolaAutoConfiguration.LOGIN_FILTER_NAME));
            assertThat(registration.getFilter()).isInstanceOf(LoginCaptureFilter.class);
            assertThat(registration.getOrder()).isEqualTo(IsolaAutoConfiguration.LOGIN_FILTER_ORDER);
        });
    }

    @Test
    void worksWithoutSpringSecurity() {
        web.withClassLoader(new FilteredClassLoader(AbstractAuthenticationEvent.class)).run(context -> {
            assertThat(context).hasBean(IsolaAutoConfiguration.FILTER_NAME);
            assertThat(context).doesNotHaveBean(IsolaAutoConfiguration.LOGIN_FILTER_NAME);
            assertThat(context).doesNotHaveBean(SecurityLoginListener.class);
        });
    }

    @Test
    void timestampsRequestsWithTheIsolaClockBean() {
        Instant simulated = Instant.parse("2030-01-01T00:00:00Z");
        List<RequestEvent> assessed = new ArrayList<>();
        IsolaEngine recording = new IsolaEngine() {
            @Override
            public ThreatAssessment assess(RequestEvent incoming) {
                assessed.add(incoming);
                return new ThreatAssessment(0.0, new Verdict.Allow(), Mode.LEARNING, List.of());
            }

            @Override
            public void observe(RequestEvent completed) {
            }
        };
        web.withBean(IsolaEngine.class, () -> recording)
                .withBean(IsolaAutoConfiguration.CLOCK_BEAN_NAME, InstantSource.class, () -> InstantSource.fixed(simulated))
                .run(context -> {
                    Filter filter = filterRegistration(context.getBean(IsolaAutoConfiguration.FILTER_NAME)).getFilter();
                    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/a");
                    filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> { });

                    assertThat(assessed).singleElement().extracting(RequestEvent::timestamp).isEqualTo(simulated);
                });
    }

    @Test
    void canBeDisabled() {
        web.withPropertyValues("isola.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(IsolaEngine.class);
            assertThat(context).doesNotHaveBean(IsolaAutoConfiguration.FILTER_NAME);
        });
    }

    @Test
    void registersNoFilterOutsideServletApplications() {
        nonWeb.run(context -> {
            assertThat(context).hasSingleBean(IsolaEngine.class);
            assertThat(context).doesNotHaveBean(IsolaAutoConfiguration.FILTER_NAME);
            assertThat(context).doesNotHaveBean(IdentityResolver.class);
        });
    }

    @Test
    void backsOffForUserBeans() {
        web.withUserConfiguration(UserBeans.class).run(context -> {
            assertThat(context).doesNotHaveBean(DefaultIsolaEngine.class);
            assertThat(context.getBean(IsolaEngine.class)).isSameAs(UserBeans.ENGINE);
            assertThat(context.getBean(IdentityResolver.class)).isSameAs(UserBeans.RESOLVER);
            assertThat(context).hasBean(IsolaAutoConfiguration.FILTER_NAME);
        });
    }

    @Test
    void appliesEngineProperties() {
        web.withPropertyValues("isola.learning.min-samples=123", "isola.limits.max-endpoint-groups=9").run(context -> {
            IsolaProperties properties = context.getBean(IsolaProperties.class);
            assertThat(properties.toEngineConfig().minLearningSamples()).isEqualTo(123);
            assertThat(properties.toEngineConfig().maxEndpointGroups()).isEqualTo(9);
        });
    }

    @Test
    void failsFastOnInvalidSettings() {
        web.withPropertyValues("isola.identity-key=" + SHORT_KEY).run(context -> assertThat(context).hasFailed());
        web.withPropertyValues("isola.identity.trusted-proxies=proxy.example.com")
                .run(context -> assertThat(context).hasFailed());
        web.withPropertyValues("isola.detection.flag-quantile=2").run(context -> assertThat(context).hasFailed());
    }

    private static FilterRegistrationBean<?> filterRegistration(Object bean) {
        assertThat(bean).isInstanceOf(FilterRegistrationBean.class);
        return (FilterRegistrationBean<?>) bean;
    }

    @Configuration(proxyBeanMethods = false)
    static class UserBeans {

        static final IsolaEngine ENGINE = new IsolaEngine() {
            @Override
            public ThreatAssessment assess(RequestEvent incoming) {
                return new ThreatAssessment(0.0, new Verdict.Allow(), Mode.LEARNING, List.of());
            }

            @Override
            public void observe(RequestEvent completed) {
            }
        };

        static final IdentityResolver RESOLVER = request -> CallerIdentity.anonymous("192.0.2.1");

        @Bean
        IsolaEngine customEngine() {
            return ENGINE;
        }

        @Bean
        IdentityResolver customResolver() {
            return RESOLVER;
        }
    }
}
