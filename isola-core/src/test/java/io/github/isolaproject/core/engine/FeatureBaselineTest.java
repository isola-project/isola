// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.isolaproject.core.Contribution;
import java.util.List;
import org.junit.jupiter.api.Test;

class FeatureBaselineTest {

    private static final List<String> NAMES = List.of("requests", "failedLogins", "ratio");
    private static final double EXACT = 1e-12;
    private static final int TOP_REASONS = 3;

    /** requests: median 10, MAD 2; failedLogins: always 0; ratio: median 0, MAD 0, mean |dev| 0.2. */
    private static final List<double[]> SAMPLE = List.of(
            new double[] {6, 0, 0.0},
            new double[] {8, 0, 0.0},
            new double[] {10, 0, 0.0},
            new double[] {12, 0, 0.0},
            new double[] {14, 0, 1.0});

    @Test
    void extremeValueIsFarAboveTheTrainingMaximumAndTheMedian() {
        FeatureBaseline baseline = FeatureBaseline.fit(NAMES, SAMPLE);
        // requests: max 14, so above 28; scale 2 * 1.4826, so at least 10 + 10 * 2.9652.
        assertEquals(14.0, baseline.max(0), EXACT);

        assertEquals(0, baseline.firstExtreme(new double[] {50, 0, 0.0}));
        assertEquals(-1, baseline.firstExtreme(new double[] {29, 0, 0.0}), "twice the maximum but only 6 sigma");
        assertEquals(-1, baseline.firstExtreme(new double[] {14, 0, 0.0}));
    }

    @Test
    void featureNeverPositiveInTrainingIsNeverExtreme() {
        FeatureBaseline baseline = FeatureBaseline.fit(NAMES, SAMPLE);

        assertEquals(-1, baseline.firstExtreme(new double[] {10, 1_000, 0.0}));
    }

    @Test
    void robustZScoreUsesTheScaledMad() {
        FeatureBaseline baseline = FeatureBaseline.fit(NAMES, SAMPLE);

        assertEquals(10.0, baseline.median(0), EXACT);
        assertEquals(10.0 / (2.0 * FeatureBaseline.MAD_TO_SIGMA), baseline.deviation(0, 20.0), EXACT);
        assertEquals(0.0, baseline.deviation(0, 10.0), EXACT);
    }

    @Test
    void zeroMadFallsBackToTheMeanAbsoluteDeviation() {
        FeatureBaseline baseline = FeatureBaseline.fit(NAMES, SAMPLE);
        double scale = 0.2 * FeatureBaseline.MEAN_ABSOLUTE_TO_SIGMA;

        assertEquals(0.5 / scale, baseline.deviation(2, 0.5), EXACT);
    }

    @Test
    void constantFeatureGivesTheCappedDeviationForAnyChange() {
        FeatureBaseline baseline = FeatureBaseline.fit(NAMES, SAMPLE);

        assertEquals(FeatureBaseline.MAX_DEVIATION, baseline.deviation(1, 1.0), EXACT);
        assertEquals(-FeatureBaseline.MAX_DEVIATION, baseline.deviation(1, -1.0), EXACT);
        assertEquals(FeatureBaseline.MAX_DEVIATION, baseline.deviation(0, 1e9), EXACT);
    }

    @Test
    void explainReturnsTheLargestDeviationsFirstAndSkipsTypicalValues() {
        FeatureBaseline baseline = FeatureBaseline.fit(NAMES, SAMPLE);

        List<Contribution> reasons = baseline.explain(new double[] {14, 3, 0.0}, TOP_REASONS);

        assertEquals(2, reasons.size());
        assertEquals("failedLogins", reasons.get(0).feature());
        assertEquals(3.0, reasons.get(0).observed(), EXACT);
        assertEquals(0.0, reasons.get(0).baselineMedian(), EXACT);
        assertEquals("requests", reasons.get(1).feature());
        assertTrue(baseline.explain(new double[] {10, 0, 0.0}, TOP_REASONS).isEmpty());
    }

    @Test
    void explainHonoursTheLimit() {
        FeatureBaseline baseline = FeatureBaseline.fit(NAMES, SAMPLE);

        assertEquals(1, baseline.explain(new double[] {20, 3, 0.9}, 1).size());
    }

    @Test
    void evenSampleUsesTheMeanOfTheMiddlePair() {
        FeatureBaseline baseline = FeatureBaseline.fit(List.of("x"), List.of(new double[] {1}, new double[] {3}));

        assertEquals(2.0, baseline.median(0), EXACT);
    }

    @Test
    void rejectsAnEmptySample() {
        assertThrows(IllegalArgumentException.class, () -> FeatureBaseline.fit(NAMES, List.of()));
    }
}
