// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ThreatAssessmentTest {

    private static final double HIGH_SCORE = 0.93;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final Contribution REASON = new Contribution("distinct_object_ids_10m", 214.0, 3.0, 41.2);

    @Test
    void shadowModeCanFlagButNeverBlock() {
        assertDoesNotThrow(() -> new ThreatAssessment(
                HIGH_SCORE, new Verdict.Flag("enumeration"), Mode.SHADOW, List.of(REASON)));
        assertThrows(IllegalArgumentException.class, () -> new ThreatAssessment(
                HIGH_SCORE, new Verdict.Block(TOO_MANY_REQUESTS), Mode.SHADOW, List.of(REASON)));
    }

    @Test
    void enforceModeCanBlock() {
        assertDoesNotThrow(() -> new ThreatAssessment(
                HIGH_SCORE, new Verdict.Block(TOO_MANY_REQUESTS), Mode.ENFORCE, List.of(REASON)));
    }

    @Test
    void scoreMustBeBetweenZeroAndOne() {
        assertThrows(IllegalArgumentException.class,
                () -> new ThreatAssessment(1.5, new Verdict.Allow(), Mode.SHADOW, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new ThreatAssessment(Double.NaN, new Verdict.Allow(), Mode.SHADOW, List.of()));
    }

    @Test
    void reasonsAreCopied() {
        List<Contribution> reasons = new ArrayList<>(List.of(REASON));
        ThreatAssessment assessment = new ThreatAssessment(HIGH_SCORE, new Verdict.Allow(), Mode.SHADOW, reasons);

        reasons.clear();

        assertDoesNotThrow(() -> assessment.topReasons().getFirst());
        assertThrows(UnsupportedOperationException.class, () -> assessment.topReasons().clear());
    }
}
