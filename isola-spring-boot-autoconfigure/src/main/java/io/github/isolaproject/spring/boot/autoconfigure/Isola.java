// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Configures how Isola treats a Spring MVC handler method or every handler of a controller. An
 * annotation on the method takes precedence over one on the controller.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface Isola {

    /**
     * Endpoint group for the handler's requests, instead of the default {@code METHOD pattern}.
     * Routes with the same group share one model, for example several read endpoints of the same
     * resource. Empty means the default.
     *
     * @return the endpoint group name, or empty
     */
    String endpointGroup() default "";
}
