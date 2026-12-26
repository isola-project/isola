// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.window;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Sliding-window state for one identity (or one client IP). Feature extractors read it before the
 * handler runs and update it after the response.
 *
 * <p>Counters and distinct sketches are created on first use from {@link CounterSpec} and
 * {@link DistinctSpec} constants, so memory is bounded by the declared specs. Scoped state (per
 * endpoint group) keeps at most {@link #MAX_SCOPES_PER_SPEC} scopes per spec; further scopes share
 * one overflow entry. No raw object IDs or usernames are stored: only HyperLogLog registers and
 * keyed hashes.
 *
 * <p>Thread-safe: concurrent requests from the same identity may read and update it at once.
 */
public final class IdentityWindow {

    /** Most scopes (endpoint groups) one spec keeps before new scopes share an overflow entry. */
    public static final int MAX_SCOPES_PER_SPEC = 32;

    /** Number of most recent arrivals kept for {@link #arrivalGapVariation(Instant, Duration)}. */
    public static final int ARRIVAL_CAPACITY = 64;

    private static final Logger LOG = LogManager.getLogger(IdentityWindow.class);

    private static final String SEQUENCE_SCOPES = "sequence";

    /** Secret per process, so sequence markers cannot be reversed by hashing candidate IDs. */
    private static final long MARKER_KEY = new SecureRandom().nextLong();

    private final Map<CounterSpec, SlidingCounter> counters = new HashMap<>();
    private final Map<CounterSpec, Scoped<SlidingCounter>> scopedCounters = new HashMap<>();
    private final Map<DistinctSpec, Scoped<SlidingDistinctCounter>> distincts = new HashMap<>();
    private Scoped<Neighbours> sequenceMarkers;
    private ArrivalTimes arrivals;
    private Instant lastSeen;
    private Instant lastFlagged;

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
     * Adds an amount to a counter kept per scope. Scoped counters are separate from the unscoped
     * counter of the same spec.
     *
     * @param spec   the counter
     * @param scope  what the count is per, usually the endpoint group
     * @param at     when it happened
     * @param amount amount to add, not negative
     */
    public synchronized void addScoped(CounterSpec spec, String scope, Instant at, long amount) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(scope, "scope");
        touch(at);
        scopedCounters.computeIfAbsent(spec, s -> new Scoped<>(s.name(), () -> new SlidingCounter(s)))
                .forWrite(scope)
                .add(at, amount);
    }

    /**
     * The sums of every scope of a scoped counter over its window ending at {@code now}, in no
     * particular order; the overflow entry, if any, is one of them.
     *
     * @param spec the counter
     * @param now  end of the window
     * @return one sum per scope, possibly zero; empty if the counter was never used
     */
    public synchronized long[] scopedSums(CounterSpec spec, Instant now) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(now, "now");
        Scoped<SlidingCounter> scoped = scopedCounters.get(spec);
        if (scoped == null) {
            return new long[0];
        }
        long[] sums = new long[scoped.size()];
        int i = 0;
        for (SlidingCounter counter : scoped.values()) {
            sums[i++] = counter.sum(now);
        }
        return sums;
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
        distincts.computeIfAbsent(spec, s -> new Scoped<>(s.name(), () -> new SlidingDistinctCounter(s)))
                .forWrite(scope)
                .add(at, item);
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
        Scoped<SlidingDistinctCounter> scoped = distincts.get(spec);
        if (scoped == null) {
            return 0L;
        }
        SlidingDistinctCounter sketch = scoped.forRead(scope);
        return sketch == null ? 0L : sketch.estimate(now);
    }

    /**
     * Records a numeric object ID in a scope and reports whether it is adjacent (one more or one
     * less) to the previous ID recorded in that scope. Only keyed hashes of the ID's neighbours
     * are kept, never the ID itself.
     *
     * @param scope     usually the endpoint group
     * @param numericId the object ID as a number
     * @param at        when it was seen
     * @return {@code true} if the ID directly follows or precedes the previous one
     */
    public synchronized boolean recordSequence(String scope, long numericId, Instant at) {
        Objects.requireNonNull(scope, "scope");
        touch(at);
        if (sequenceMarkers == null) {
            sequenceMarkers = new Scoped<>(SEQUENCE_SCOPES, Neighbours::new);
        }
        return sequenceMarkers.forWrite(scope).advance(numericId);
    }

    /**
     * Records a request arrival for {@link #arrivalGapVariation(Instant, Duration)}.
     *
     * @param at when the request arrived
     */
    public synchronized void recordArrival(Instant at) {
        touch(at);
        if (arrivals == null) {
            arrivals = new ArrivalTimes(ARRIVAL_CAPACITY);
        }
        arrivals.record(at);
    }

    /**
     * Coefficient of variation of the gaps between recent arrivals inside the window.
     *
     * @param now    end of the window
     * @param window how far back to look
     * @return the coefficient, or empty when there are too few arrivals
     * @see ArrivalTimes#gapVariation(Instant, Duration)
     */
    public synchronized OptionalDouble arrivalGapVariation(Instant now, Duration window) {
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(window, "window");
        return arrivals == null ? OptionalDouble.empty() : arrivals.gapVariation(now, window);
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

    /**
     * Records that a request of this identity was flagged.
     *
     * @param at when
     */
    public synchronized void markFlagged(Instant at) {
        Objects.requireNonNull(at, "at");
        if (lastFlagged == null || at.isAfter(lastFlagged)) {
            lastFlagged = at;
        }
    }

    /**
     * Whether a request of this identity was flagged less than {@code window} before {@code now}.
     *
     * @param now    current time
     * @param window how long a flag counts
     * @return {@code true} if flagged recently
     */
    public synchronized boolean flaggedWithin(Instant now, Duration window) {
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(window, "window");
        return lastFlagged != null && lastFlagged.plus(window).isAfter(now);
    }

    private void touch(Instant at) {
        Objects.requireNonNull(at, "at");
        if (at.isAfter(lastSeen)) {
            lastSeen = at;
        }
    }

    /** Per-scope state of one spec, capped at {@link #MAX_SCOPES_PER_SPEC} scopes plus an overflow entry. */
    private static final class Scoped<T> {

        private final String specName;
        private final Supplier<T> factory;
        private final Map<String, T> byScope = new HashMap<>();
        private T overflow;

        Scoped(String specName, Supplier<T> factory) {
            this.specName = specName;
            this.factory = factory;
        }

        T forWrite(String scope) {
            T entry = byScope.get(scope);
            if (entry != null) {
                return entry;
            }
            if (byScope.size() < MAX_SCOPES_PER_SPEC) {
                entry = factory.get();
                byScope.put(scope, entry);
                return entry;
            }
            if (overflow == null) {
                LOG.debug("Scope limit reached; further scopes share one entry: spec={}, limit={}",
                        specName, MAX_SCOPES_PER_SPEC);
                overflow = factory.get();
            }
            return overflow;
        }

        T forRead(String scope) {
            T entry = byScope.get(scope);
            if (entry != null || byScope.size() < MAX_SCOPES_PER_SPEC) {
                return entry;
            }
            return overflow;
        }

        int size() {
            return byScope.size() + (overflow == null ? 0 : 1);
        }

        Iterable<T> values() {
            if (overflow == null) {
                return byScope.values();
            }
            List<T> all = new ArrayList<>(byScope.values());
            all.add(overflow);
            return all;
        }
    }

    /** Keyed hashes of the IDs one below and one above the previous ID of a scope. */
    private static final class Neighbours {

        private boolean present;
        private long below;
        private long above;

        boolean advance(long numericId) {
            long hash = Hash64.keyed(numericId, MARKER_KEY);
            boolean adjacent = present && (hash == below || hash == above);
            below = Hash64.keyed(numericId - 1, MARKER_KEY);
            above = Hash64.keyed(numericId + 1, MARKER_KEY);
            present = true;
            return adjacent;
        }
    }
}
