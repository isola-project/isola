// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Sliding-window state for one identity (or one client IP). Feature extractors read it before the
 * handler runs and update it after the response.
 *
 * <p>Counters and distinct sketches are created on first use from {@link CounterSpec} and
 * {@link DistinctSpec} constants, so memory is bounded by the declared specs: each distinct spec
 * keeps at most {@link #MAX_SCOPES_PER_SPEC} scopes, and further scopes share one overflow sketch.
 * No raw object IDs are stored, only HyperLogLog registers.
 *
 * <p>Thread-safe: concurrent requests from the same identity may read and update it at once.
 */
public final class IdentityWindow {

    /** Most scopes (endpoint groups) one distinct spec keeps before new scopes share an overflow sketch. */
    public static final int MAX_SCOPES_PER_SPEC = 32;

    private static final Logger LOG = LogManager.getLogger(IdentityWindow.class);

    private final Map<CounterSpec, SlidingCounter> counters = new HashMap<>();
    private final Map<DistinctSpec, ScopedSketches> distincts = new HashMap<>();
    private Instant lastSeen;

    /**
     * Creates an empty window.
     *
     * @param createdAt when the identity was first seen; starts the idle clock
     */
    public IdentityWindow(Instant createdAt) {
        lastSeen = Objects.requireNonNull(createdAt, "createdAt");
    }

    /**
     * Adds an amount to a counter.
     *
     * @param spec   the counter
     * @param at     when it happened
     * @param amount amount to add, not negative
     */
    public synchronized void add(CounterSpec spec, Instant at, long amount) {
        Objects.requireNonNull(spec, "spec");
        touch(at);
        counters.computeIfAbsent(spec, SlidingCounter::new).add(at, amount);
    }

    /**
     * Sums a counter over its window ending at {@code now}.
     *
     * @param spec the counter
     * @param now  end of the window
     * @return the sum, zero if the counter was never used
     */
    public synchronized long sum(CounterSpec spec, Instant now) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(now, "now");
        SlidingCounter counter = counters.get(spec);
        return counter == null ? 0L : counter.sum(now);
    }

    /**
     * Records an item in a distinct sketch.
     *
     * @param spec  the sketch
     * @param scope what the count is per, usually the endpoint group
     * @param item  the item, for example an object ID
     * @param at    when it was seen
     */
    public synchronized void addDistinct(DistinctSpec spec, String scope, String item, Instant at) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(item, "item");
        touch(at);
        distincts.computeIfAbsent(spec, ScopedSketches::new).forWrite(scope).add(at, item);
    }

    /**
     * Estimates the distinct items in one scope over the window ending at {@code now}. A scope
     * beyond {@link #MAX_SCOPES_PER_SPEC} reports the shared overflow sketch.
     *
     * @param spec  the sketch
     * @param scope what the count is per
     * @param now   end of the window
     * @return the estimate, zero if nothing was recorded
     */
    public synchronized long distinct(DistinctSpec spec, String scope, Instant now) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(now, "now");
        ScopedSketches sketches = distincts.get(spec);
        if (sketches == null) {
            return 0L;
        }
        SlidingDistinctCounter sketch = sketches.forRead(scope);
        return sketch == null ? 0L : sketch.estimate(now);
    }

    /**
     * The latest instant recorded so far.
     *
     * @return when this identity was last active
     */
    public synchronized Instant lastSeen() {
        return lastSeen;
    }

    /**
     * Whether the identity has been inactive for at least {@code ttl}; an idle window can be
     * dropped by its store.
     *
     * @param now current time
     * @param ttl inactivity limit, positive
     * @return {@code true} if idle
     */
    public synchronized boolean isIdle(Instant now, Duration ttl) {
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(ttl, "ttl");
        if (ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("ttl must be positive: " + ttl);
        }
        return !lastSeen.plus(ttl).isAfter(now);
    }

    private void touch(Instant at) {
        Objects.requireNonNull(at, "at");
        if (at.isAfter(lastSeen)) {
            lastSeen = at;
        }
    }

    /** The per-scope sketches of one distinct spec, capped at {@link #MAX_SCOPES_PER_SPEC}. */
    private static final class ScopedSketches {

        private final DistinctSpec spec;
        private final Map<String, SlidingDistinctCounter> byScope = new HashMap<>();
        private SlidingDistinctCounter overflow;

        ScopedSketches(DistinctSpec spec) {
            this.spec = spec;
        }

        SlidingDistinctCounter forWrite(String scope) {
            SlidingDistinctCounter sketch = byScope.get(scope);
            if (sketch != null) {
                return sketch;
            }
            if (byScope.size() < MAX_SCOPES_PER_SPEC) {
                sketch = new SlidingDistinctCounter(spec);
                byScope.put(scope, sketch);
                return sketch;
            }
            if (overflow == null) {
                LOG.debug("Distinct scope limit reached; further scopes share one sketch: spec={}, limit={}",
                        spec.name(), MAX_SCOPES_PER_SPEC);
                overflow = new SlidingDistinctCounter(spec);
            }
            return overflow;
        }

        SlidingDistinctCounter forRead(String scope) {
            SlidingDistinctCounter sketch = byScope.get(scope);
            if (sketch != null || byScope.size() < MAX_SCOPES_PER_SPEC) {
                return sketch;
            }
            return overflow;
        }
    }
}
