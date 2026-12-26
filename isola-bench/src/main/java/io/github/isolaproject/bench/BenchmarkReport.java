// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Per-session results against the targets: at least 90% of attack sessions detected per gated
 * class, at most 0.1% of normal sessions flagged. A session counts as detected (or as a false
 * positive) when any of its requests is flagged. Normal sessions that start before the
 * evaluation window are not scored.
 */
public final class BenchmarkReport {

    /** Minimum share of gated attack sessions detected, per class. */
    public static final double DETECTION_TARGET = 0.90;

    /** Maximum share of normal sessions flagged. */
    public static final double FALSE_POSITIVE_TARGET = 0.001;

    private static final String GUARD_PREFIX = "guard rule ";
    private static final String MODEL_PREFIX = "anomaly score";
    private static final String DEVIATION_PREFIX = "deviation rule: ";
    private static final double PERCENT = 100.0;

    private final Map<SessionKind, List<SessionOutcome>> byKind = new EnumMap<>(SessionKind.class);
    private final long requests;

    /**
     * Builds the report.
     *
     * @param outcomes        every session's outcome
     * @param evaluationStart normal sessions starting earlier are not scored
     */
    public BenchmarkReport(List<SessionOutcome> outcomes, Instant evaluationStart) {
        long total = 0;
        for (SessionOutcome outcome : outcomes) {
            total += outcome.session().calls().size();
            Session session = outcome.session();
            if (session.kind().isAttack() || !session.start().isBefore(evaluationStart)) {
                byKind.computeIfAbsent(session.kind(), kind -> new ArrayList<>()).add(outcome);
            }
        }
        this.requests = total;
    }

    /**
     * Share of sessions of a kind that were flagged.
     *
     * @param kind the session kind
     * @return the flagged share, or NaN when there are no sessions
     */
    public double flaggedShare(SessionKind kind) {
        return share(byKind.getOrDefault(kind, List.of()));
    }

    /**
     * Detection rate of a class over its gated kinds.
     *
     * @param attackClass the class
     * @return the detected share
     */
    public double detectionRate(AttackClass attackClass) {
        return share(gatedOutcomes(attackClass));
    }

    /**
     * Share of scored normal sessions with any flag.
     *
     * @return the false positive rate
     */
    public double falsePositiveRate() {
        return share(normalOutcomes());
    }

    /**
     * Violations of the targets.
     *
     * @return one line per violated target; empty when the gate passes
     */
    public List<String> gateFailures() {
        List<String> failures = new ArrayList<>();
        for (AttackClass attackClass : AttackClass.values()) {
            double rate = detectionRate(attackClass);
            if (!(rate >= DETECTION_TARGET)) {
                failures.add("%s detection %s < %s".formatted(attackClass, percent(rate), percent(DETECTION_TARGET)));
            }
        }
        double falsePositives = falsePositiveRate();
        if (!(falsePositives <= FALSE_POSITIVE_TARGET)) {
            failures.add("normal false positives %s > %s".formatted(percent(falsePositives), percent(FALSE_POSITIVE_TARGET)));
        }
        return failures;
    }

    /**
     * The report as Markdown tables.
     *
     * @return Markdown text
     */
    public String toMarkdown() {
        StringBuilder out = new StringBuilder();
        out.append("Requests replayed: ").append(requests).append("\n\n");
        out.append("| Gate | Value | Target | Result |\n| --- | --- | --- | --- |\n");
        for (AttackClass attackClass : AttackClass.values()) {
            double rate = detectionRate(attackClass);
            out.append("| %s detection (%d sessions) | %s | >= %s | %s |\n".formatted(attackClass,
                    gatedOutcomes(attackClass).size(), percent(rate), percent(DETECTION_TARGET),
                    rate >= DETECTION_TARGET ? "pass" : "FAIL"));
        }
        double falsePositives = falsePositiveRate();
        out.append("| Normal sessions flagged (%d sessions) | %s | <= %s | %s |\n\n".formatted(normalOutcomes().size(),
                percent(falsePositives), percent(FALSE_POSITIVE_TARGET),
                falsePositives <= FALSE_POSITIVE_TARGET ? "pass" : "FAIL"));

        out.append("| Session kind | Gated | Sessions | Flagged | Median requests to first flag | First flags by source |\n");
        out.append("| --- | --- | --- | --- | --- | --- |\n");
        for (Map.Entry<SessionKind, List<SessionOutcome>> entry : byKind.entrySet()) {
            SessionKind kind = entry.getKey();
            List<SessionOutcome> outcomes = entry.getValue();
            out.append("| %s | %s | %d | %s | %s | %s |\n".formatted(kind,
                    kind.isGated() ? "yes" : "no", outcomes.size(), percent(share(outcomes)),
                    medianRequestsToFirstFlag(outcomes), sources(outcomes)));
        }
        return out.toString();
    }

    private List<SessionOutcome> gatedOutcomes(AttackClass attackClass) {
        return byKind.entrySet().stream()
                .filter(entry -> entry.getKey().attackClass() == attackClass && entry.getKey().isGated())
                .flatMap(entry -> entry.getValue().stream())
                .toList();
    }

    private List<SessionOutcome> normalOutcomes() {
        return byKind.entrySet().stream()
                .filter(entry -> !entry.getKey().isAttack())
                .flatMap(entry -> entry.getValue().stream())
                .toList();
    }

    private static double share(List<SessionOutcome> outcomes) {
        if (outcomes.isEmpty()) {
            return Double.NaN;
        }
        return (double) outcomes.stream().filter(SessionOutcome::flagged).count() / outcomes.size();
    }

    private static String medianRequestsToFirstFlag(List<SessionOutcome> outcomes) {
        List<Integer> counts = outcomes.stream().filter(SessionOutcome::flagged)
                .map(outcome -> outcome.firstFlag() + 1).sorted().toList();
        return counts.isEmpty() ? "-" : Integer.toString(counts.get(counts.size() / 2));
    }

    private static String sources(List<SessionOutcome> outcomes) {
        Map<String, Long> counts = outcomes.stream().filter(SessionOutcome::flagged)
                .collect(Collectors.groupingBy(outcome -> source(outcome.firstReason()), TreeMap::new, Collectors.counting()));
        if (counts.isEmpty()) {
            return "-";
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
                .map(entry -> entry.getKey() + " " + entry.getValue())
                .collect(Collectors.joining(", "));
    }

    static String source(String reason) {
        if (reason == null) {
            return "unknown";
        }
        if (reason.startsWith(GUARD_PREFIX)) {
            String rest = reason.substring(GUARD_PREFIX.length());
            int end = rest.indexOf(':');
            return "guard " + (end < 0 ? rest : rest.substring(0, end));
        }
        if (reason.startsWith(DEVIATION_PREFIX)) {
            String rest = reason.substring(DEVIATION_PREFIX.length());
            int end = rest.indexOf(' ');
            return "deviation " + (end < 0 ? rest : rest.substring(0, end));
        }
        return reason.startsWith(MODEL_PREFIX) ? "model" : "other";
    }

    private static String percent(double share) {
        return Double.isNaN(share) ? "n/a" : String.format(Locale.ROOT, "%.2f%%", share * PERCENT);
    }
}
