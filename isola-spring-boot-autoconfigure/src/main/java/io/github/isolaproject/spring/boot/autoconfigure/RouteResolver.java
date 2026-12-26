// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.BeanFactoryUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

/**
 * Finds the route pattern of a request before the {@code DispatcherServlet} runs, by asking the
 * application's handler mappings (the same beans, in the same order, that the dispatcher uses). The mappings run against a wrapper that keeps every attribute
 * they set, so the real request is left untouched.
 *
 * <p>Requests that match no route share one group per standard HTTP method ({@code OTHER} for
 * any other method token), so scanners probing random paths or inventing methods cannot create
 * unbounded endpoint groups.
 */
public final class RouteResolver {

    /** Route pattern used for requests that match no handler. */
    public static final String UNMATCHED = "(unmatched)";

    /** Method name used for unmatched requests with a non-standard method. */
    public static final String OTHER_METHOD = "OTHER";

    private static final Set<String> STANDARD_METHODS =
            Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE");

    private static final Logger LOG = LogManager.getLogger(RouteResolver.class);

    private final Supplier<List<HandlerMapping>> handlerMappings;

    /**
     * Creates a resolver.
     *
     * @param handlerMappings the application's handler mappings, in priority order; read on every
     *                        call and may return {@code null} while they are not available yet
     */
    public RouteResolver(Supplier<List<HandlerMapping>> handlerMappings) {
        this.handlerMappings = Objects.requireNonNull(handlerMappings, "handlerMappings");
    }

    /**
     * Creates a resolver over every {@link HandlerMapping} bean of a context, ordered as the
     * {@code DispatcherServlet} orders them. The beans are looked up on first use, after the
     * context has started.
     *
     * @param context the application context
     * @return the resolver
     */
    public static RouteResolver fromContext(ApplicationContext context) {
        Objects.requireNonNull(context, "context");
        return new RouteResolver(new Supplier<>() {
            private volatile List<HandlerMapping> mappings;

            @Override
            public List<HandlerMapping> get() {
                List<HandlerMapping> found = mappings;
                if (found == null) {
                    found = new ArrayList<>(BeanFactoryUtils.beansOfTypeIncludingAncestors(
                            context, HandlerMapping.class, true, false).values());
                    AnnotationAwareOrderComparator.sort(found);
                    found = List.copyOf(found);
                    mappings = found;
                }
                return found;
            }
        });
    }

    /**
     * Resolves a request's route.
     *
     * @param request the incoming request
     * @return the endpoint group, object ID and whether the handler is ignored; requests that
     *         match no route get {@code METHOD (unmatched)} and no object ID
     */
    public Route resolve(HttpServletRequest request) {
        List<HandlerMapping> mappings = handlerMappings.get();
        if (mappings != null) {
            IsolatedAttributesRequest probe = new IsolatedAttributesRequest(request);
            ServletRequestPathUtils.parseAndCache(probe);
            for (HandlerMapping mapping : mappings) {
                Route route = match(mapping, probe, request.getMethod());
                if (route != null) {
                    return route;
                }
            }
        }
        String method = STANDARD_METHODS.contains(request.getMethod()) ? request.getMethod() : OTHER_METHOD;
        return new Route(method + " " + UNMATCHED, null);
    }

    private static Route match(HandlerMapping mapping, IsolatedAttributesRequest probe, String method) {
        HandlerExecutionChain chain;
        try {
            chain = mapping.getHandler(probe);
        } catch (Exception e) {
            LOG.debug("Handler mapping failed while resolving the route: mapping={}", mapping.getClass().getName(), e);
            return null;
        }
        if (chain == null || !(probe.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) instanceof String pattern)) {
            return null;
        }
        String group = method + " " + pattern;
        boolean ignored = false;
        if (chain.getHandler() instanceof HandlerMethod handler) {
            ignored = isIgnored(handler);
            group = configuredGroup(handler, group);
        }
        return new Route(group, lastPathVariable(probe), ignored);
    }

    private static String configuredGroup(HandlerMethod handler, String defaultGroup) {
        Isola annotation = handler.getMethodAnnotation(Isola.class);
        if (annotation == null) {
            annotation = AnnotatedElementUtils.findMergedAnnotation(handler.getBeanType(), Isola.class);
        }
        if (annotation == null || annotation.endpointGroup().isBlank()) {
            return defaultGroup;
        }
        return annotation.endpointGroup().strip();
    }

    private static boolean isIgnored(HandlerMethod handler) {
        return handler.hasMethodAnnotation(IsolaIgnore.class)
                || AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), IsolaIgnore.class);
    }

    private static String lastPathVariable(HttpServletRequest probe) {
        if (!(probe.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> variables)) {
            return null;
        }
        Object last = null;
        for (Object value : variables.values()) {
            last = value;
        }
        return last == null ? null : last.toString();
    }

    /** Keeps attribute changes local, so handler mappings cannot alter the real request. */
    private static final class IsolatedAttributesRequest extends HttpServletRequestWrapper {

        private static final Object REMOVED = new Object();

        private final Map<String, Object> local = new HashMap<>();

        IsolatedAttributesRequest(HttpServletRequest request) {
            super(request);
        }

        @Override
        public Object getAttribute(String name) {
            Object value = local.get(name);
            if (value == REMOVED) {
                return null;
            }
            return value != null ? value : super.getAttribute(name);
        }

        @Override
        public Enumeration<String> getAttributeNames() {
            Set<String> names = new LinkedHashSet<>(Collections.list(super.getAttributeNames()));
            local.forEach((name, value) -> {
                if (value == REMOVED) {
                    names.remove(name);
                } else {
                    names.add(name);
                }
            });
            return Collections.enumeration(names);
        }

        @Override
        public void setAttribute(String name, Object value) {
            local.put(name, value == null ? REMOVED : value);
        }

        @Override
        public void removeAttribute(String name) {
            local.put(name, REMOVED);
        }
    }
}
