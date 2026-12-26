// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import java.time.InstantSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.event.AbstractAuthenticationEvent;
import org.springframework.web.servlet.DispatcherServlet;

/**
 * Auto-configures Isola: an {@link IsolaEngine} from {@code isola.*} properties and, in a Spring
 * MVC application, the {@link IsolaFilter}. Disable with {@code isola.enabled=false}.
 */
@AutoConfiguration
@ConditionalOnClass(IsolaEngine.class)
@ConditionalOnBooleanProperty(name = IsolaProperties.PREFIX + ".enabled", matchIfMissing = true)
@EnableConfigurationProperties(IsolaProperties.class)
public class IsolaAutoConfiguration {

    /**
     * Order of the Isola filter: just after Spring Security's filter chain (-100), so the
     * authenticated principal is known when the caller is identified.
     */
    public static final int FILTER_ORDER = -90;

    /** Name of the filter registration. */
    public static final String FILTER_NAME = "isolaFilter";

    /**
     * Name of an optional {@link InstantSource} bean that timestamps requests instead of the
     * system clock, for simulations and benchmarks that replay traffic in compressed time.
     */
    public static final String CLOCK_BEAN_NAME = "isolaClock";

    /**
     * Order of the login capture filter: before Spring Security's filter chain (-100), so it sees
     * logins that Spring Security answers itself.
     */
    public static final int LOGIN_FILTER_ORDER = -110;

    /** Name of the login capture filter registration. */
    public static final String LOGIN_FILTER_NAME = "isolaLoginCaptureFilter";

    @Bean
    @ConditionalOnMissingBean(IsolaEngine.class)
    DefaultIsolaEngine isolaEngine(IsolaProperties properties) {
        DefaultIsolaEngine.Builder builder = DefaultIsolaEngine.builder().config(properties.toEngineConfig());
        byte[] key = properties.identityKeyBytes();
        if (key != null) {
            builder.identityKey(key);
        }
        return builder.build();
    }

    /** The Spring MVC integration. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(DispatcherServlet.class)
    static class ServletConfiguration {

        @Bean
        @ConditionalOnMissingBean
        IdentityResolver isolaIdentityResolver(IsolaProperties properties) {
            IsolaProperties.Identity identity = properties.getIdentity();
            return new DefaultIdentityResolver(TrustedProxies.of(identity.getTrustedProxies()), identity.getApiKeyHeader());
        }

        @Bean
        @ConditionalOnMissingBean
        FlaggedEventPublisher isolaFlaggedEventPublisher(ApplicationEventPublisher publisher) {
            return new FlaggedEventPublisher(publisher);
        }

        @Bean
        @ConditionalOnMissingBean(name = FILTER_NAME)
        FilterRegistrationBean<IsolaFilter> isolaFilter(IsolaEngine engine, IdentityResolver identityResolver,
                IsolaProperties properties, ObjectProvider<AssessmentListener> listeners,
                @Qualifier(CLOCK_BEAN_NAME) ObjectProvider<InstantSource> clock, ApplicationContext context) {
            IsolaFilter filter = new IsolaFilter(engine, identityResolver, RouteResolver.fromContext(context),
                    properties.getExcludePaths(), listeners.orderedStream().toList(),
                    clock.getIfAvailable(InstantSource::system));
            FilterRegistrationBean<IsolaFilter> registration = new FilterRegistrationBean<>(filter);
            registration.setName(FILTER_NAME);
            registration.setOrder(FILTER_ORDER);
            return registration;
        }

        /** Login attempts from Spring Security's authentication events. */
        @Configuration(proxyBeanMethods = false)
        @ConditionalOnClass(AbstractAuthenticationEvent.class)
        static class SecurityLoginConfiguration {

            @Bean
            @ConditionalOnMissingBean
            SecurityLoginListener isolaSecurityLoginListener() {
                return new SecurityLoginListener();
            }

            @Bean
            @ConditionalOnMissingBean(name = LOGIN_FILTER_NAME)
            FilterRegistrationBean<LoginCaptureFilter> isolaLoginCaptureFilter(
                    @Qualifier(FILTER_NAME) FilterRegistrationBean<IsolaFilter> isolaFilter) {
                FilterRegistrationBean<LoginCaptureFilter> registration =
                        new FilterRegistrationBean<>(new LoginCaptureFilter(isolaFilter.getFilter()));
                registration.setName(LOGIN_FILTER_NAME);
                registration.setOrder(LOGIN_FILTER_ORDER);
                return registration;
            }
        }
    }
}
