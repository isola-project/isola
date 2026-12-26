// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BenchmarkReportTest {

    private static final Instant EVALUATION = Instant.parse("2026-01-06T00:00:00Z");

    private static SessionOutcome outcome(SessionKind kind, Instant start, boolean flagged) {
        Session session = new Session(0, kind, List.of(new TimedCall(start, HttpCall.get("/a", "192.0.2.1"))));
        return new SessionOutcome(session, flagged ? 0 : -1, flagged ? "anomaly score 0.9" : null, flagged ? 1 : 0);
    }

    private static List<SessionOutcome> passing() {
        List<SessionOutcome> outcomes = new ArrayList<>();
        for (AttackClass attackClass : AttackClass.values()) {
            SessionKind kind = switch (attackClass) {
                case ENUMERATION -> SessionKind.ENUMERATION;
                case CREDENTIAL_STUFFING -> SessionKind.CREDENTIAL_STUFFING;
                case SCRAPING -> SessionKind.SCRAPING;
                case RESOURCE_ABUSE -> SessionKind.SEARCH_FLOOD;
            };
            for (int i = 0; i < 10; i++) {
                outcomes.add(outcome(kind, EVALUATION, i < 9));
            }
        }
        for (int i = 0; i < 1000; i++) {
            outcomes.add(outcome(SessionKind.CUSTOMER, EVALUATION, i == 0));
        }
        return outcomes;
    }

    @Test
    void passesAtExactlyTheTargets() {
        BenchmarkReport report = new BenchmarkReport(passing(), EVALUATION);

        assertThat(report.detectionRate(AttackClass.SCRAPING)).isEqualTo(0.9);
        assertThat(report.falsePositiveRate()).isEqualTo(0.001);
        assertThat(report.gateFailures()).isEmpty();
        assertThat(report.toMarkdown()).contains("| SCRAPING detection (10 sessions) | 90.00% | >= 90.00% | pass |");
    }

    @Test
    void failsBelowTheDetectionTargetOrAboveTheFalsePositiveTarget() {
        List<SessionOutcome> outcomes = passing();
        outcomes.add(outcome(SessionKind.ENUMERATION, EVALUATION, false));
        outcomes.add(outcome(SessionKind.VISITOR, EVALUATION, true));

        assertThat(new BenchmarkReport(outcomes, EVALUATION).gateFailures())
                .hasSize(2)
                .anySatisfy(line -> assertThat(line).startsWith("ENUMERATION detection"))
                .anySatisfy(line -> assertThat(line).startsWith("normal false positives"));
    }

    @Test
    void ignoresNormalSessionsBeforeTheEvaluationWindowAndUngatedKinds() {
        List<SessionOutcome> outcomes = passing();
        outcomes.add(outcome(SessionKind.CUSTOMER, EVALUATION.minusSeconds(1), true));
        outcomes.add(outcome(SessionKind.SCRAPING_SLOW, EVALUATION, false));

        BenchmarkReport report = new BenchmarkReport(outcomes, EVALUATION);

        assertThat(report.gateFailures()).isEmpty();
        assertThat(report.flaggedShare(SessionKind.SCRAPING_SLOW)).isZero();
    }

    @Test
    void namesTheSourceOfAFlag() {
        assertThat(BenchmarkReport.source("guard rule usernames-per-ip: x = 20 (limit 20)")).isEqualTo("guard usernames-per-ip");
        assertThat(BenchmarkReport.source("anomaly score 0.712 (threshold 0.650); x")).isEqualTo("model");
        assertThat(BenchmarkReport.source("deviation rule: requestSizeRatio = 30 (baseline median 1, training max 4)"))
                .isEqualTo("deviation requestSizeRatio");
        assertThat(BenchmarkReport.source("something else")).isEqualTo("other");
        assertThat(BenchmarkReport.source(null)).isEqualTo("unknown");
    }
}
