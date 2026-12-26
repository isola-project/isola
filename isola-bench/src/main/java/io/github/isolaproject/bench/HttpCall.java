// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One HTTP request a simulated client sends.
 *
 * @param method   HTTP method
 * @param path     path without query string
 * @param params   query or form parameters, in order
 * @param jsonBody JSON request body, or {@code null}
 * @param clientIp the client's address
 */
public record HttpCall(String method, String path, Map<String, String> params, String jsonBody, String clientIp) {

    public HttpCall {
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(path, "path");
        params = Collections.unmodifiableMap(new LinkedHashMap<>(params));
        Objects.requireNonNull(clientIp, "clientIp");
    }

    /**
     * A GET request.
     *
     * @param path     the path
     * @param clientIp the client's address
     * @return the call
     */
    public static HttpCall get(String path, String clientIp) {
        return new HttpCall("GET", path, Map.of(), null, clientIp);
    }

    /**
     * A GET request with one query parameter.
     *
     * @param path     the path
     * @param name     parameter name
     * @param value    parameter value
     * @param clientIp the client's address
     * @return the call
     */
    public static HttpCall get(String path, String name, String value, String clientIp) {
        return new HttpCall("GET", path, Map.of(name, value), null, clientIp);
    }

    /**
     * A form login.
     *
     * @param username the username
     * @param password the password
     * @param clientIp the client's address
     * @return the call
     */
    public static HttpCall login(String username, String password, String clientIp) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("username", username);
        form.put("password", password);
        return new HttpCall("POST", "/login", form, null, clientIp);
    }

    /**
     * A logout.
     *
     * @param clientIp the client's address
     * @return the call
     */
    public static HttpCall logout(String clientIp) {
        return new HttpCall("POST", "/logout", Map.of(), null, clientIp);
    }

    /**
     * A POST with a JSON body.
     *
     * @param path     the path
     * @param json     the body
     * @param clientIp the client's address
     * @return the call
     */
    public static HttpCall postJson(String path, String json, String clientIp) {
        return new HttpCall("POST", path, Map.of(), json, clientIp);
    }

    /**
     * Whether this is a login request.
     *
     * @return {@code true} for {@code POST /login}
     */
    public boolean isLogin() {
        return "POST".equals(method) && "/login".equals(path);
    }
}
