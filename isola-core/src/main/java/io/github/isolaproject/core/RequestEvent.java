// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * The only input the engine sees about a request. It never carries bodies, headers or query
 * strings. Transport adapters (Servlet, WebFlux, gRPC, Camel) build one per request.
 *
 * <p>An event is assessed before the handler runs, when {@code status}, {@code responseBytes} and
 * {@code latency} are not known yet ({@link #STATUS_UNKNOWN}, zero and {@link Duration#ZERO}), and
 * observed after the response with those fields filled in.
 *
 * @param timestamp     when the request arrived
 * @param identity      resolved caller: principal, API key or client IP; hashed before storage
 * @param clientIp      network address of the client, after trusted-proxy resolution; equals
 *                      {@code identity} when the caller is identified by IP only
 * @param endpointGroup route pattern or configured group, for example {@code GET /accounts/{id}}
 * @param objectId      path variable that names the resource, or {@code null} when there is none
 * @param login         the login attempt on a login endpoint, or {@code null} for other requests
 * @param status        HTTP-style status code, or {@link #STATUS_UNKNOWN} before the response
 * @param requestBytes  request size in bytes
 * @param responseBytes response size in bytes; zero before the response
 * @param latency       handler latency; {@link Duration#ZERO} before the response
 */
public record RequestEvent(
        Instant timestamp,
        String identity,
        String clientIp,
        String endpointGroup,
        String objectId,
        LoginAttempt login,
        int status,
        long requestBytes,
        long responseBytes,
        Duration latency) {

    /** Status value used before the response is known. */
    public static final int STATUS_UNKNOWN = 0;

    private static final int MAX_STATUS = 999;

    public RequestEvent {
        Objects.requireNonNull(timestamp, "timestamp");
        requireNotBlank("identity", identity);
        requireNotBlank("clientIp", clientIp);
        requireNotBlank("endpointGroup", endpointGroup);
        if (objectId != null && objectId.isBlank()) {
            throw new IllegalArgumentException("objectId must be null or not blank");
        }
        if (status < STATUS_UNKNOWN || status > MAX_STATUS) {
            throw new IllegalArgumentException("status out of range: " + status);
        }
        if (requestBytes < 0 || responseBytes < 0) {
            throw new IllegalArgumentException("byte counts must not be negative");
        }
        Objects.requireNonNull(latency, "latency");
        if (latency.isNegative()) {
            throw new IllegalArgumentException("latency must not be negative: " + latency);
        }
    }

    /**
     * Creates the event for an incoming request, before the response is known.
     *
     * @param timestamp     when the request arrived
     * @param identity      resolved caller
     * @param clientIp      client address
     * @param endpointGroup endpoint group
     * @param objectId      resource identifier, or {@code null}
     * @param requestBytes  request size in bytes
     * @return an event with no login attempt, unknown status, zero response bytes and zero latency
     */
    public static RequestEvent incoming(Instant timestamp, String identity, String clientIp, String endpointGroup,
            String objectId, long requestBytes) {
        return new RequestEvent(timestamp, identity, clientIp, endpointGroup, objectId, null,
                STATUS_UNKNOWN, requestBytes, 0L, Duration.ZERO);
    }

    /**
     * Returns this event with a login attempt attached.
     *
     * @param attempt the login attempt, or {@code null} to remove it
     * @return a new event
     */
    public RequestEvent withLogin(LoginAttempt attempt) {
        return new RequestEvent(timestamp, identity, clientIp, endpointGroup, objectId, attempt,
                status, requestBytes, responseBytes, latency);
    }

    /**
     * Returns this event completed with the response details. A login attempt is kept as is; set
     * its outcome with {@link #withLogin(LoginAttempt)}.
     *
     * @param responseStatus status code of the response
     * @param bytesSent      response size in bytes
     * @param handlerLatency time spent producing the response
     * @return a new, completed event
     */
    public RequestEvent completed(int responseStatus, long bytesSent, Duration handlerLatency) {
        return new RequestEvent(timestamp, identity, clientIp, endpointGroup, objectId, login,
                responseStatus, requestBytes, bytesSent, handlerLatency);
    }

    /**
     * Whether the response details are present.
     *
     * @return {@code true} once {@link #completed(int, long, Duration)} produced this event
     */
    public boolean isCompleted() {
        return status != STATUS_UNKNOWN;
    }

    private static void requireNotBlank(String name, String value) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
