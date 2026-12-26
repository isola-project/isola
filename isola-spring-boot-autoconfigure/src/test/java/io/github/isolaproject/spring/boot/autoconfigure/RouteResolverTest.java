// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

class RouteResolverTest {

    private static AnnotationConfigWebApplicationContext context;
    private static RouteResolver resolver;

    @BeforeAll
    static void startContext() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(WebConfig.class);
        context.refresh();
        resolver = RouteResolver.fromContext(context);
    }

    @AfterAll
    static void closeContext() {
        context.close();
    }

    @Test
    void resolvesTheRoutePatternAndTheLastPathVariable() {
        assertEquals(new Route("GET /accounts/{id}", "1001"), resolver.resolve(new MockHttpServletRequest("GET", "/accounts/1001")));
        assertEquals(new Route("GET /accounts/{accountId}/transactions/{txId}", "t-9"),
                resolver.resolve(new MockHttpServletRequest("GET", "/accounts/7/transactions/t-9")));
    }

    @Test
    void handlersAnnotatedWithIsolaIgnoreAreIgnored() {
        assertEquals(new Route("GET /health/deep", null, true), resolver.resolve(new MockHttpServletRequest("GET", "/health/deep")));
        assertEquals(new Route("GET /internal/{id}", "3", true), resolver.resolve(new MockHttpServletRequest("GET", "/internal/3")));
        assertFalse(resolver.resolve(new MockHttpServletRequest("GET", "/accounts/1")).ignored());
    }

    @Test
    void isolaAnnotationsNameTheEndpointGroup() {
        assertEquals(new Route("reports", "q1"), resolver.resolve(new MockHttpServletRequest("GET", "/reports/q1")));
        assertEquals(new Route("reports", "9"), resolver.resolve(new MockHttpServletRequest("GET", "/reports/9/pages")));
        assertEquals(new Route("report-export", "q1"), resolver.resolve(new MockHttpServletRequest("GET", "/reports/q1/export")));
        assertEquals(new Route("GET /reports/{id}/raw", "q2"), resolver.resolve(new MockHttpServletRequest("GET", "/reports/q2/raw")));
    }

    @Test
    void routesWithoutPathVariablesHaveNoObjectId() {
        assertEquals(new Route("POST /login", null), resolver.resolve(new MockHttpServletRequest("POST", "/login")));
    }

    @Test
    void unmatchedRequestsShareOneGroupPerMethod() {
        assertEquals(new Route("GET (unmatched)", null), resolver.resolve(new MockHttpServletRequest("GET", "/wp-admin/x.php")));
        assertEquals(new Route("GET (unmatched)", null), resolver.resolve(new MockHttpServletRequest("GET", "/.env")));
        assertEquals(new Route("DELETE (unmatched)", null), resolver.resolve(new MockHttpServletRequest("DELETE", "/login")));
    }

    @Test
    void unmatchedNonStandardMethodsShareOneGroup() {
        assertEquals(new Route("OTHER (unmatched)", null), resolver.resolve(new MockHttpServletRequest("FOO", "/x")));
        assertEquals(new Route("OTHER (unmatched)", null), resolver.resolve(new MockHttpServletRequest("BAR", "/y")));
    }

    @Test
    void leavesTheRequestAttributesUntouched() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/accounts/1001");
        request.setAttribute("existing", "kept");

        resolver.resolve(request);

        assertEquals(List.of("existing"), Collections.list(request.getAttributeNames()));
        assertNull(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
    }

    @Test
    void worksBeforeTheMappingsAreAvailable() {
        RouteResolver early = new RouteResolver(() -> null);

        assertEquals(new Route("GET (unmatched)", null), early.resolve(new MockHttpServletRequest("GET", "/accounts/1")));
    }

    @Test
    void aFailingMappingIsSkipped() {
        HandlerMapping failing = request -> {
            throw new IllegalStateException("boom");
        };
        List<HandlerMapping> mappings = new ArrayList<>(context.getBeansOfType(HandlerMapping.class).values());
        AnnotationAwareOrderComparator.sort(mappings);
        mappings.addFirst(failing);
        RouteResolver withFailure = new RouteResolver(() -> mappings);

        assertEquals(new Route("GET /accounts/{id}", "5"), withFailure.resolve(new MockHttpServletRequest("GET", "/accounts/5")));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfig {

        @Bean
        AccountsController accountsController() {
            return new AccountsController();
        }

        @Bean
        InternalController internalController() {
            return new InternalController();
        }

        @Bean
        ReportsController reportsController() {
            return new ReportsController();
        }
    }

    @RestController
    @Isola(endpointGroup = "reports")
    static class ReportsController {

        @GetMapping("/reports/{id}")
        String report(@PathVariable String id) {
            return id;
        }

        @GetMapping("/reports/{id}/pages")
        String pages(@PathVariable String id) {
            return id;
        }

        @Isola(endpointGroup = "report-export")
        @GetMapping("/reports/{id}/export")
        String export(@PathVariable String id) {
            return id;
        }

        @Isola
        @GetMapping("/reports/{id}/raw")
        String raw(@PathVariable String id) {
            return id;
        }
    }

    @RestController
    @IsolaIgnore
    static class InternalController {

        @GetMapping("/internal/{id}")
        String internal(@PathVariable String id) {
            return id;
        }
    }

    @RestController
    static class AccountsController {

        @GetMapping("/accounts/{id}")
        String account(@PathVariable String id) {
            return id;
        }

        @GetMapping("/accounts/{accountId}/transactions/{txId}")
        String transaction(@PathVariable String accountId, @PathVariable String txId) {
            return accountId + txId;
        }

        @IsolaIgnore
        @GetMapping("/health/deep")
        String deepHealth() {
            return "up";
        }

        @PostMapping("/login")
        String login() {
            return "ok";
        }
    }
}
