// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Keeps the Java Isolation Forest honest against scikit-learn, the reference implementation.
 * Fixtures come from {@code training/export_sklearn_fixtures.py}.
 */
class SklearnParityTest {

    /** Same trees must give the same scores, up to floating-point noise. */
    private static final double SCORING_TOLERANCE = 1e-12;

    /** Isola's own training must reach scikit-learn's AUROC on the same data, within this margin. */
    private static final double AUROC_TOLERANCE = 0.01;

    private static final int ANOMALY_LABEL = 1;

    @Test
    void scoresMatchScikitLearnForTheSameTrees() {
        SklearnFixtures.ScoringFixture fixture = SklearnFixtures.scoring();

        for (int i = 0; i < fixture.points().size(); i++) {
            double actual = fixture.forest().score(fixture.points().get(i));
            assertEquals(fixture.expectedScores()[i], actual, SCORING_TOLERANCE, "point " + i);
        }
    }

    @Test
    void trainingQualityMatchesScikitLearn() {
        SklearnFixtures.TrainingFixture fixture = SklearnFixtures.training();

        double total = 0.0;
        for (int seed = 0; seed < fixture.seedCount(); seed++) {
            IsolationForest forest = IsolationForest.fit(
                    fixture.training(), IsolationForestConfig.defaults().withSeed(seed));
            total += auroc(forest, fixture.test(), fixture.labels());
        }
        double meanAuroc = total / fixture.seedCount();

        assertTrue(Math.abs(meanAuroc - fixture.referenceMeanAuroc()) <= AUROC_TOLERANCE,
                "Isola mean AUROC " + meanAuroc + " vs scikit-learn " + fixture.referenceMeanAuroc());
    }

    /**
     * Area under the ROC curve via the Mann-Whitney U statistic: the probability that a random
     * anomaly scores higher than a random normal point, with ties counted as one half.
     */
    static double auroc(IsolationForest forest, List<double[]> points, int[] labels) {
        double[] scores = points.stream().mapToDouble(forest::score).toArray();
        Integer[] order = new Integer[scores.length];
        Arrays.setAll(order, i -> i);
        Arrays.sort(order, (a, b) -> Double.compare(scores[a], scores[b]));

        double anomalyRankSum = 0.0;
        long anomalies = 0;
        int i = 0;
        while (i < order.length) {
            int j = i;
            while (j + 1 < order.length && scores[order[j + 1]] == scores[order[i]]) {
                j++;
            }
            double averageRank = (i + j) / 2.0 + 1.0;
            for (int k = i; k <= j; k++) {
                if (labels[order[k]] == ANOMALY_LABEL) {
                    anomalyRankSum += averageRank;
                    anomalies++;
                }
            }
            i = j + 1;
        }
        long normals = scores.length - anomalies;
        double u = anomalyRankSum - anomalies * (anomalies + 1) / 2.0;
        return u / ((double) anomalies * normals);
    }
}
