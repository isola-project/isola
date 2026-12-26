// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import io.github.isolaproject.demo.DemoData;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.StringJoiner;

/**
 * Generates labeled sessions for a {@link Scenario}: customers and visitors throughout, attacks in
 * the evaluation window. Deterministic for a given seed.
 *
 * <p>The last {@link #ATTACKER_ACCOUNTS} customers are attacker-controlled accounts and never
 * appear in normal sessions, so an attack never shares history with a real customer.
 */
public final class TrafficGenerator {

    /** Customers reserved for attackers (the last ones in {@link DemoData#customers()}). */
    public static final int ATTACKER_ACCOUNTS = 10;

    private static final double TYPO_RATE = 0.05;
    private static final double MOBILE_RATE = 0.10;
    private static final int OFFICE_EVERY_NTH_CUSTOMER = 7;
    private static final int OFFICE_IPS = 5;
    private static final double LOGOUT_RATE = 0.6;
    private static final double CUSTOMER_THINK_MEAN_SECONDS = 8;
    private static final double VISITOR_THINK_MEAN_SECONDS = 6;
    private static final double MIN_THINK_SECONDS = 1;
    private static final int MIN_CUSTOMER_ACTIONS = 3;
    private static final int EXTRA_CUSTOMER_ACTIONS = 13;
    private static final int MIN_VISITOR_REQUESTS = 3;
    private static final int EXTRA_VISITOR_REQUESTS = 18;
    private static final int BROWSED_PAGES = 20;
    private static final int TRANSACTION_PAGES_BROWSED = 3;
    private static final List<String> SEARCH_WORDS =
            List.of("lamp", "kettle", "desk", "camera", "eco", "pro", "smart", "bicycle", "silent", "backpack");
    private static final Duration ATTACK_END_MARGIN = Duration.ofHours(3);
    private static final double SECONDS_PER_HOUR = 3600;
    private static final double NANOS_PER_SECOND = 1e9;
    private static final int IP_OCTETS = 256;
    private static final int ROTATING_IPS = 20;
    private static final int ATTEMPTS_PER_ROTATING_IP = 5;

    private final Scenario scenario;
    private final SplittableRandom random;
    private final List<String> normalCustomers;
    private final List<String> attackerAccounts;
    private int nextSessionId;

    private TrafficGenerator(Scenario scenario) {
        this.scenario = scenario;
        this.random = new SplittableRandom(scenario.seed());
        List<String> customers = DemoData.customers();
        this.normalCustomers = customers.subList(0, customers.size() - ATTACKER_ACCOUNTS);
        this.attackerAccounts = customers.subList(customers.size() - ATTACKER_ACCOUNTS, customers.size());
    }

    /**
     * Generates every session of a scenario.
     *
     * @param scenario the scenario
     * @return sessions, ordered by ID (not by start time)
     */
    public static List<Session> generate(Scenario scenario) {
        return new TrafficGenerator(scenario).run();
    }

    private List<Session> run() {
        List<Session> sessions = new ArrayList<>();
        for (Instant at : arrivals(scenario.customerSessionsPerHour())) {
            sessions.add(customer(at));
        }
        for (Instant at : arrivals(scenario.visitorSessionsPerHour())) {
            sessions.add(visitor(at));
        }
        int gated = scenario.gatedAttacksPerClass();
        int slow = scenario.slowAttacksPerKind();
        addAttacks(sessions, SessionKind.ENUMERATION, gated);
        addAttacks(sessions, SessionKind.CREDENTIAL_STUFFING, gated);
        addAttacks(sessions, SessionKind.SCRAPING, gated);
        addAttacks(sessions, SessionKind.SEARCH_FLOOD, gated / 2);
        addAttacks(sessions, SessionKind.OVERSIZED_REPORTS, gated - gated / 2);
        addAttacks(sessions, SessionKind.ENUMERATION_SLOW, slow);
        addAttacks(sessions, SessionKind.CREDENTIAL_STUFFING_ROTATING, slow);
        addAttacks(sessions, SessionKind.SCRAPING_SLOW, slow);
        return sessions;
    }

    private List<Instant> arrivals(double perHour) {
        List<Instant> arrivals = new ArrayList<>();
        double meanGapSeconds = SECONDS_PER_HOUR / perHour;
        Instant at = scenario.start().plus(seconds(exponential(meanGapSeconds)));
        while (at.isBefore(scenario.end())) {
            arrivals.add(at);
            at = at.plus(seconds(exponential(meanGapSeconds)));
        }
        return arrivals;
    }

    private void addAttacks(List<Session> sessions, SessionKind kind, int count) {
        Instant from = scenario.evaluationStartTime();
        long windowSeconds = Duration.between(from, scenario.end().minus(ATTACK_END_MARGIN)).toSeconds();
        for (int i = 0; i < count; i++) {
            Instant at = from.plusSeconds(random.nextLong(Math.max(1, windowSeconds)));
            sessions.add(attack(kind, at));
        }
    }

    private Session attack(SessionKind kind, Instant at) {
        return switch (kind) {
            case ENUMERATION -> enumeration(at, kind, 100, 200, 0.3, 1.5);
            case ENUMERATION_SLOW -> enumeration(at, kind, 40, 60, 30, 90);
            case CREDENTIAL_STUFFING -> credentialStuffing(at);
            case CREDENTIAL_STUFFING_ROTATING -> rotatingStuffing(at);
            case SCRAPING -> scraping(at);
            case SCRAPING_SLOW -> slowScraping(at);
            case SEARCH_FLOOD -> searchFlood(at);
            case OVERSIZED_REPORTS -> oversizedReports(at);
            case CUSTOMER, VISITOR -> throw new IllegalArgumentException("not an attack: " + kind);
        };
    }

    // ---------------------------------------------------------------- normal traffic

    private Session customer(Instant at) {
        int index = random.nextInt(normalCustomers.size());
        String user = normalCustomers.get(index);
        String ip = random.nextDouble() < MOBILE_RATE ? randomIp("100.100.") : customerIp(index);
        List<Long> accounts = DemoData.accountsOf(user);
        Builder session = new Builder(SessionKind.CUSTOMER, at);
        if (random.nextDouble() < TYPO_RATE) {
            session.send(HttpCall.login(user, DemoData.password(user) + "!", ip)).pause(uniform(2, 6));
        }
        session.send(HttpCall.login(user, DemoData.password(user), ip)).pause(uniform(0.5, 2));
        session.send(HttpCall.get("/api/me", ip));
        int actions = MIN_CUSTOMER_ACTIONS + random.nextInt(EXTRA_CUSTOMER_ACTIONS);
        for (int i = 0; i < actions; i++) {
            session.pause(think(CUSTOMER_THINK_MEAN_SECONDS));
            long account = accounts.get(random.nextInt(accounts.size()));
            double choice = random.nextDouble();
            if (choice < 0.25) {
                session.send(HttpCall.get("/api/accounts/" + account, ip));
            } else if (choice < 0.50) {
                session.send(HttpCall.get("/api/accounts/" + account + "/transactions", "page",
                        Integer.toString(random.nextInt(TRANSACTION_PAGES_BROWSED)), ip));
            } else if (choice < 0.70) {
                session.send(HttpCall.get("/api/products", "page", Integer.toString(random.nextInt(BROWSED_PAGES)), ip));
            } else if (choice < 0.85) {
                session.send(HttpCall.get("/api/products/" + (1 + random.nextInt(DemoData.PRODUCTS)), ip));
            } else if (choice < 0.95) {
                session.send(HttpCall.get("/api/search", "q", SEARCH_WORDS.get(random.nextInt(SEARCH_WORDS.size())), ip));
            } else {
                session.send(HttpCall.postJson("/api/reports", reportBody(accounts, 0), ip));
            }
        }
        if (random.nextDouble() < LOGOUT_RATE) {
            session.pause(think(CUSTOMER_THINK_MEAN_SECONDS)).send(HttpCall.logout(ip));
        }
        return session.build();
    }

    private Session visitor(Instant at) {
        String ip = randomIp("100.80.");
        Builder session = new Builder(SessionKind.VISITOR, at);
        int page = random.nextInt(BROWSED_PAGES);
        int requests = MIN_VISITOR_REQUESTS + random.nextInt(EXTRA_VISITOR_REQUESTS);
        for (int i = 0; i < requests; i++) {
            if (i > 0) {
                session.pause(think(VISITOR_THINK_MEAN_SECONDS));
            }
            if (i == 0 || random.nextDouble() < 0.4) {
                page = random.nextDouble() < 0.5 ? page + 1 : random.nextInt(BROWSED_PAGES);
                session.send(HttpCall.get("/api/products", "page", Integer.toString(page), ip));
            } else {
                int id = page * DemoData.PRODUCTS_PER_PAGE + 1 + random.nextInt(DemoData.PRODUCTS_PER_PAGE);
                session.send(HttpCall.get("/api/products/" + Math.min(id, DemoData.PRODUCTS), ip));
            }
        }
        return session.build();
    }

    // ---------------------------------------------------------------- attacks

    private Session enumeration(Instant at, SessionKind kind, int minRequests, int maxRequests, double minGap,
            double maxGap) {
        String user = attackerAccounts.get(random.nextInt(attackerAccounts.size()));
        String ip = randomIp("45.");
        Builder session = new Builder(kind, at);
        session.send(HttpCall.login(user, DemoData.password(user), ip)).pause(uniform(0.5, 2));
        session.send(HttpCall.get("/api/me", ip));
        int requests = minRequests + random.nextInt(maxRequests - minRequests + 1);
        long span = DemoData.lastAccountId() - DemoData.FIRST_ACCOUNT_ID - maxRequests;
        long first = DemoData.FIRST_ACCOUNT_ID + random.nextLong(Math.max(1, span));
        for (int i = 0; i < requests; i++) {
            session.pause(uniform(minGap, maxGap)).send(HttpCall.get("/api/accounts/" + (first + i), ip));
        }
        return session.build();
    }

    private Session credentialStuffing(Instant at) {
        String ip = randomIp("45.");
        Builder session = new Builder(SessionKind.CREDENTIAL_STUFFING, at);
        int attempts = 40 + random.nextInt(41);
        for (int i = 0; i < attempts; i++) {
            if (i > 0) {
                session.pause(uniform(1, 3));
            }
            session.send(stuffingAttempt(ip));
        }
        return session.build();
    }

    private Session rotatingStuffing(Instant at) {
        List<String> ips = new ArrayList<>(ROTATING_IPS);
        for (int i = 0; i < ROTATING_IPS; i++) {
            ips.add(randomIp("45."));
        }
        Builder session = new Builder(SessionKind.CREDENTIAL_STUFFING_ROTATING, at);
        for (int i = 0; i < ROTATING_IPS * ATTEMPTS_PER_ROTATING_IP; i++) {
            if (i > 0) {
                session.pause(uniform(2, 5));
            }
            session.send(stuffingAttempt(ips.get(i % ROTATING_IPS)));
        }
        return session.build();
    }

    private HttpCall stuffingAttempt(String ip) {
        double choice = random.nextDouble();
        if (choice < 0.60) {
            return HttpCall.login("victim" + random.nextInt(1_000_000), "Summer2026!", ip);
        }
        String user = normalCustomers.get(random.nextInt(normalCustomers.size()));
        // About 2% of attempts use a leaked password that still works.
        String password = choice < 0.98 ? "Winter2025?" : DemoData.password(user);
        return HttpCall.login(user, password, ip);
    }

    private Session scraping(Instant at) {
        String ip = randomIp("45.");
        Builder session = new Builder(SessionKind.SCRAPING, at);
        int pages = 40 + random.nextInt(60);
        for (int page = 0; page < pages; page++) {
            if (page > 0) {
                session.pause(uniform(0.5, 1.5));
            }
            session.send(HttpCall.get("/api/products", "page", Integer.toString(page), ip));
        }
        int details = 100 + random.nextInt(101);
        int first = 1 + random.nextInt(DemoData.PRODUCTS - details);
        for (int i = 0; i < details; i++) {
            session.pause(uniform(0.3, 1.2)).send(HttpCall.get("/api/products/" + (first + i), ip));
        }
        return session.build();
    }

    private Session slowScraping(Instant at) {
        String ip = randomIp("45.");
        Builder session = new Builder(SessionKind.SCRAPING_SLOW, at);
        int first = 1 + random.nextInt(DemoData.PRODUCTS - DemoData.PRODUCTS_PER_PAGE * 2);
        for (int i = 0; i < 60; i++) {
            if (i > 0) {
                session.pause(uniform(20, 60));
            }
            session.send(i % 2 == 0
                    ? HttpCall.get("/api/products", "page", Integer.toString(i / 2), ip)
                    : HttpCall.get("/api/products/" + (first + i), ip));
        }
        return session.build();
    }

    private Session searchFlood(Instant at) {
        String user = attackerAccounts.get(random.nextInt(attackerAccounts.size()));
        String ip = randomIp("45.");
        Builder session = new Builder(SessionKind.SEARCH_FLOOD, at);
        session.send(HttpCall.login(user, DemoData.password(user), ip));
        int requests = 700 + random.nextInt(201);
        for (int i = 0; i < requests; i++) {
            session.pause(uniform(0.05, 0.1))
                    .send(HttpCall.get("/api/search", "q", SEARCH_WORDS.get(random.nextInt(SEARCH_WORDS.size())), ip));
        }
        return session.build();
    }

    private Session oversizedReports(Instant at) {
        String user = attackerAccounts.get(random.nextInt(attackerAccounts.size()));
        String ip = randomIp("45.");
        Builder session = new Builder(SessionKind.OVERSIZED_REPORTS, at);
        session.send(HttpCall.login(user, DemoData.password(user), ip));
        List<Long> accounts = DemoData.accountsOf(user);
        int requests = 30 + random.nextInt(21);
        for (int i = 0; i < requests; i++) {
            session.pause(uniform(2, 6))
                    .send(HttpCall.postJson("/api/reports", reportBody(accounts, 2_000 + random.nextInt(2_001)), ip));
        }
        return session.build();
    }

    // ---------------------------------------------------------------- helpers

    private String reportBody(List<Long> ownAccounts, int extraAccountIds) {
        StringJoiner ids = new StringJoiner(",", "[", "]");
        ownAccounts.forEach(id -> ids.add(Long.toString(id)));
        for (int i = 0; i < extraAccountIds; i++) {
            ids.add(Long.toString(DemoData.FIRST_ACCOUNT_ID + random.nextInt(1_000_000)));
        }
        return "{\"accountIds\":" + ids + ",\"from\":\"2026-01\",\"to\":\"2026-03\",\"merchants\":[\"Grocer\"]}";
    }

    private static String customerIp(int index) {
        if (index % OFFICE_EVERY_NTH_CUSTOMER == 0) {
            return "198.18.0." + (1 + index % OFFICE_IPS);
        }
        return "100.64." + (index / IP_OCTETS) + "." + (index % IP_OCTETS);
    }

    private String randomIp(String prefix) {
        StringBuilder ip = new StringBuilder(prefix);
        int octets = 4 - (int) prefix.chars().filter(c -> c == '.').count();
        for (int i = 0; i < octets; i++) {
            ip.append(i == 0 ? "" : ".").append(i == octets - 1 ? 1 + random.nextInt(IP_OCTETS - 2) : random.nextInt(IP_OCTETS));
        }
        return ip.toString();
    }

    private Duration think(double meanSeconds) {
        return seconds(Math.max(MIN_THINK_SECONDS, exponential(meanSeconds)));
    }

    private Duration uniform(double minSeconds, double maxSeconds) {
        return seconds(minSeconds + random.nextDouble() * (maxSeconds - minSeconds));
    }

    private double exponential(double mean) {
        return -mean * Math.log(1.0 - random.nextDouble());
    }

    private static Duration seconds(double value) {
        return Duration.ofNanos((long) (value * NANOS_PER_SECOND));
    }

    /** Builds one session's timed calls. */
    private final class Builder {

        private final SessionKind kind;
        private final List<TimedCall> calls = new ArrayList<>();
        private Instant now;

        Builder(SessionKind kind, Instant start) {
            this.kind = kind;
            this.now = start;
        }

        Builder send(HttpCall call) {
            calls.add(new TimedCall(now, call));
            return this;
        }

        Builder pause(Duration duration) {
            now = now.plus(duration);
            return this;
        }

        Session build() {
            return new Session(nextSessionId++, kind, calls);
        }
    }
}
