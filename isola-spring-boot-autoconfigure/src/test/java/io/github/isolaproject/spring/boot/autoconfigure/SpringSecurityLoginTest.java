// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.github.isolaproject.core.engine.GroupStatus;
import jakarta.servlet.Filter;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/** Logins reported by Spring Security's authentication events reach the engine exactly once. */
class SpringSecurityLoginTest {

    private static final String ATTACKER = "203.0.113.66";
    private static final String ACCOUNT_GROUP = "GET /accounts/{id}";

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;

    @BeforeEach
    void startApplication() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("test", Map.of("isola.learning.min-samples", "100000")));
        context.register(App.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(filter(IsolaAutoConfiguration.LOGIN_FILTER_NAME),
                        context.getBean("springSecurityFilterChain", Filter.class),
                        filter(IsolaAutoConfiguration.FILTER_NAME))
                .build();
    }

    @AfterEach
    void stopApplication() {
        context.close();
    }

    private Filter filter(String registrationName) {
        return ((FilterRegistrationBean<?>) context.getBean(registrationName)).getFilter();
    }

    private Optional<GroupStatus> group(String name) {
        return context.getBean(DefaultIsolaEngine.class).status().stream()
                .filter(status -> status.endpointGroup().equals(name))
                .findFirst();
    }

    private static MockHttpServletRequestBuilder formLogin(String username, String password) {
        return post("/login").param("username", username).param("password", password)
                .with(request -> {
                    request.setRemoteAddr(ATTACKER);
                    return request;
                });
    }

    private static String basic(String username, String password) {
        return "Basic " + Base64.getEncoder()
                .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void formLoginsAnsweredBySpringSecurityAreObservedOnce() throws Exception {
        mvc.perform(formLogin("alice", "secret")).andExpect(status().is3xxRedirection());

        assertThat(group(IsolaFilter.LOGIN_GROUP)).hasValueSatisfying(login -> assertThat(login.samples()).isEqualTo(1));
    }

    @Test
    void credentialStuffingIsFlaggedByTheUsernameGuardRule() throws Exception {
        for (int i = 0; i < 25; i++) {
            mvc.perform(formLogin("user" + i, "guess")).andExpect(status().is3xxRedirection());
        }

        List<IsolaFlaggedEvent> events = context.getBean(FlaggedEvents.class).events;
        assertThat(events).isNotEmpty().allSatisfy(event -> {
            assertThat(event.endpointGroup()).isEqualTo(IsolaFilter.LOGIN_GROUP);
            assertThat(event.reason()).matches("guard rule (failed-logins|usernames)-.*");
        });
        // The 21st distinct username from one IP trips the username rule first.
        assertThat(events.getFirst().reason()).contains("usernames-per-ip");
    }

    @Test
    void successfulBasicAuthIsObservedWithTheRequest() throws Exception {
        mvc.perform(get("/accounts/7").header(HttpHeaders.AUTHORIZATION, basic("alice", "secret")))
                .andExpect(status().isOk());

        assertThat(group(ACCOUNT_GROUP)).hasValueSatisfying(accounts -> assertThat(accounts.samples()).isEqualTo(1));
        assertThat(group(IsolaFilter.LOGIN_GROUP)).isEmpty();
    }

    @Test
    void failedBasicAuthIsObservedUnderTheRoute() throws Exception {
        mvc.perform(get("/accounts/7").header(HttpHeaders.AUTHORIZATION, basic("alice", "wrong")))
                .andExpect(status().isUnauthorized());

        assertThat(group(ACCOUNT_GROUP)).hasValueSatisfying(accounts -> assertThat(accounts.samples()).isEqualTo(1));
    }

    @Test
    void requestsWithoutLoginsAreNotObservedByTheCaptureFilter() throws Exception {
        mvc.perform(get("/accounts/7")).andExpect(status().isUnauthorized());

        assertThat(context.getBean(DefaultIsolaEngine.class).status()).isEmpty();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableWebSecurity
    @Import(IsolaAutoConfiguration.class)
    static class App {

        @Bean
        SecurityFilterChain security(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
                    .formLogin(Customizer.withDefaults())
                    .httpBasic(Customizer.withDefaults())
                    .csrf(csrf -> csrf.disable())
                    .build();
        }

        @Bean
        UserDetailsService users() {
            return new InMemoryUserDetailsManager(
                    User.withUsername("alice").password("{noop}secret").roles("USER").build());
        }

        @Bean
        AccountsController accountsController() {
            return new AccountsController();
        }

        @Bean
        FlaggedEvents flaggedEvents() {
            return new FlaggedEvents();
        }
    }

    @RestController
    static class AccountsController {

        @GetMapping("/accounts/{id}")
        String account(@PathVariable("id") String id) {
            return id;
        }
    }

    static class FlaggedEvents {

        final List<IsolaFlaggedEvent> events = new CopyOnWriteArrayList<>();

        @EventListener
        void onFlagged(IsolaFlaggedEvent event) {
            events.add(event);
        }
    }
}
