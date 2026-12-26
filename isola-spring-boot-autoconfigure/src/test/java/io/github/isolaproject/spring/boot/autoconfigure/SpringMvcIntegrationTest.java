// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.isolaproject.core.IsolaEngine;
import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.core.Verdict;
import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.github.isolaproject.core.engine.GroupStatus;
import io.github.isolaproject.core.engine.GuardRule;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/** Runs the auto-configured filter and the real engine inside Spring MVC. */
class SpringMvcIntegrationTest {

    private static final String CLIENT = "198.51.100.4";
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
        FilterRegistrationBean<?> registration =
                (FilterRegistrationBean<?>) context.getBean(IsolaAutoConfiguration.FILTER_NAME);
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(registration.getFilter()).build();
    }

    @AfterEach
    void stopApplication() {
        context.close();
    }

    private GroupStatus groupStatus(String group) {
        return context.getBean(DefaultIsolaEngine.class).status().stream()
                .filter(s -> s.endpointGroup().equals(group))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void handlersSeeTheAssessmentAndRequestsAreLearnedPerRoute() throws Exception {
        for (int id = 1; id <= 5; id++) {
            String uri = "/accounts/" + id;
            mvc.perform(get(uri).with(r -> {
                r.setRemoteAddr(CLIENT);
                return r;
            })).andExpect(status().isOk()).andExpect(content().string("LEARNING Allow"));
        }

        GroupStatus accounts = groupStatus(ACCOUNT_GROUP);
        assertThat(accounts.mode()).isEqualTo(Mode.LEARNING);
        assertThat(accounts.samples()).isEqualTo(5);
    }

    @Test
    void excludedPathsAreNotAssessed() throws Exception {
        mvc.perform(get("/actuator/ping")).andExpect(status().isOk()).andExpect(content().string("unbound"));

        assertThat(context.getBean(DefaultIsolaEngine.class).status())
                .extracting(GroupStatus::endpointGroup)
                .doesNotContain("GET /actuator/ping");
    }

    @Test
    void ignoredHandlersAreNotAssessed() throws Exception {
        mvc.perform(get("/ignored")).andExpect(status().isOk()).andExpect(content().string("unbound"));

        assertThat(context.getBean(DefaultIsolaEngine.class).status()).isEmpty();
    }

    @Test
    void anIgnoredHandlerThatThrowsRunsOnce() {
        Controller controller = context.getBean(Controller.class);

        assertThatThrownBy(() -> mvc.perform(get("/ignored/failing"))).hasRootCauseMessage("handler failed");
        assertThat(controller.failingCalls.get()).isEqualTo(1);
    }

    @Test
    void guardRulesFlagAFloodWhileStillLearning() throws Exception {
        int limit = (int) GuardRule.defaults().stream()
                .filter(rule -> rule.name().equals("request-flood"))
                .findFirst()
                .orElseThrow()
                .limit();
        String last = "";
        for (int i = 0; i <= limit; i++) {
            last = mvc.perform(get("/accounts/" + i).with(r -> {
                r.setRemoteAddr(CLIENT);
                return r;
            })).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        }

        assertThat(last).isEqualTo("LEARNING Flag");
        assertThat(context.getBean(FlaggedEvents.class).events).singleElement().satisfies(event -> {
            assertThat(event.endpointGroup()).isEqualTo(ACCOUNT_GROUP);
            assertThat(event.reason()).contains("request-flood");
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import(IsolaAutoConfiguration.class)
    static class App {

        @Bean
        Controller controller() {
            return new Controller();
        }

        @Bean
        FlaggedEvents flaggedEvents() {
            return new FlaggedEvents();
        }
    }

    static class FlaggedEvents {

        final List<IsolaFlaggedEvent> events = new CopyOnWriteArrayList<>();

        @EventListener
        void onFlagged(IsolaFlaggedEvent event) {
            events.add(event);
        }
    }

    @RestController
    static class Controller {

        @GetMapping("/accounts/{id}")
        String account(@PathVariable("id") String id) {
            ThreatAssessment assessment = IsolaEngine.CURRENT.get();
            return assessment.mode() + " " + verdictName(assessment.verdict());
        }

        final AtomicInteger failingCalls = new AtomicInteger();

        @IsolaIgnore
        @GetMapping("/ignored")
        String ignored() {
            return IsolaEngine.CURRENT.isBound() ? "bound" : "unbound";
        }

        @IsolaIgnore
        @GetMapping("/ignored/failing")
        String ignoredFailing() {
            failingCalls.incrementAndGet();
            throw new IllegalStateException("handler failed");
        }

        @GetMapping("/actuator/ping")
        String ping() {
            return IsolaEngine.CURRENT.isBound() ? "bound" : "unbound";
        }

        private static String verdictName(Verdict verdict) {
            return verdict.getClass().getSimpleName();
        }
    }
}
