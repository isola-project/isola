// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class IsolationForestTest {

    private static final long DATA_SEED = 1L;
    private static final int CLUSTER_POINTS = 1_000;
    private static final int DIMENSIONS = 3;
    private static final double FAR_AWAY = 25.0;
    private static final double CLEAR_ANOMALY_SCORE = 0.7;
    private static final double NORMAL_SCORE_CEILING = 0.5;
    private static final int SMALL_TRAINING_SET = 10;

    @Test
    void clearOutlierScoresHigherThanEveryClusterPoint() {
        List<double[]> cluster = gaussianCluster(CLUSTER_POINTS, DIMENSIONS);
        IsolationForest forest = IsolationForest.fit(cluster, IsolationForestConfig.defaults());

        double outlierScore = forest.score(new double[] {FAR_AWAY, -FAR_AWAY, FAR_AWAY});

        assertTrue(outlierScore > CLEAR_ANOMALY_SCORE, "outlier score was " + outlierScore);
        for (double[] point : cluster) {
            assertTrue(forest.score(point) < outlierScore);
        }
    }

    @Test
    void typicalPointsScoreBelowOneHalf() {
        List<double[]> cluster = gaussianCluster(CLUSTER_POINTS, DIMENSIONS);
        IsolationForest forest = IsolationForest.fit(cluster, IsolationForestConfig.defaults());

        assertTrue(forest.score(new double[DIMENSIONS]) < NORMAL_SCORE_CEILING);
    }

    @Test
    void sameSeedGivesIdenticalScores() {
        List<double[]> cluster = gaussianCluster(CLUSTER_POINTS, DIMENSIONS);
        IsolationForest first = IsolationForest.fit(cluster, IsolationForestConfig.defaults());
        IsolationForest second = IsolationForest.fit(cluster, IsolationForestConfig.defaults());

        assertArrayEquals(scores(first, cluster), scores(second, cluster));
    }

    @Test
    void differentSeedsGiveDifferentForests() {
        List<double[]> cluster = gaussianCluster(CLUSTER_POINTS, DIMENSIONS);
        IsolationForestConfig config = IsolationForestConfig.defaults();
        IsolationForest first = IsolationForest.fit(cluster, config);
        IsolationForest second = IsolationForest.fit(cluster, config.withSeed(config.seed() + 1));

        assertNotEquals(first.score(cluster.getFirst()), second.score(cluster.getFirst()));
    }

    @Test
    void sampleSizeIsCappedAtTheTrainingSize() {
        IsolationForest forest = IsolationForest.fit(
                gaussianCluster(SMALL_TRAINING_SET, DIMENSIONS), IsolationForestConfig.defaults());

        assertEquals(SMALL_TRAINING_SET, forest.sampleSize());
        assertEquals(IsolationForestConfig.DEFAULT_TREE_COUNT, forest.treeCount());
        assertEquals(DIMENSIONS, forest.featureCount());
    }

    @Test
    void constantDataProducesValidScores() {
        List<double[]> constant = new ArrayList<>();
        for (int i = 0; i < SMALL_TRAINING_SET; i++) {
            constant.add(new double[] {1.0, 1.0});
        }
        IsolationForest forest = IsolationForest.fit(constant, IsolationForestConfig.defaults());

        double score = forest.score(new double[] {1.0, 1.0});
        assertTrue(score > 0.0 && score <= 1.0, "score was " + score);
    }

    @Test
    void trainingDataIsCopied() {
        List<double[]> cluster = gaussianCluster(CLUSTER_POINTS, DIMENSIONS);
        IsolationForest forest = IsolationForest.fit(cluster, IsolationForestConfig.defaults());
        double[] probe = new double[DIMENSIONS];
        double before = forest.score(probe);

        for (double[] point : cluster) {
            point[0] = FAR_AWAY;
        }

        assertEquals(before, forest.score(probe));
    }

    @Test
    void rejectsTooFewPoints() {
        assertThrows(IllegalArgumentException.class,
                () -> IsolationForest.fit(List.of(new double[] {1.0}), IsolationForestConfig.defaults()));
    }

    @Test
    void rejectsRaggedPoints() {
        List<double[]> ragged = List.of(new double[] {1.0, 2.0}, new double[] {1.0});
        assertThrows(IllegalArgumentException.class,
                () -> IsolationForest.fit(ragged, IsolationForestConfig.defaults()));
    }

    @Test
    void rejectsNonFiniteTrainingValues() {
        List<double[]> withNaN = List.of(new double[] {1.0}, new double[] {Double.NaN});
        assertThrows(IllegalArgumentException.class,
                () -> IsolationForest.fit(withNaN, IsolationForestConfig.defaults()));
    }

    @Test
    void rejectsWrongVectorLengthAndNonFiniteValuesWhenScoring() {
        IsolationForest forest = IsolationForest.fit(
                gaussianCluster(SMALL_TRAINING_SET, DIMENSIONS), IsolationForestConfig.defaults());

        assertThrows(IllegalArgumentException.class, () -> forest.score(new double[DIMENSIONS + 1]));
        assertThrows(IllegalArgumentException.class,
                () -> forest.score(new double[] {0.0, Double.POSITIVE_INFINITY, 0.0}));
    }

    @Test
    void heightLimitIsCeilingOfLogTwo() {
        assertEquals(1, IsolationForest.heightLimit(2));
        assertEquals(2, IsolationForest.heightLimit(3));
        assertEquals(8, IsolationForest.heightLimit(IsolationForestConfig.DEFAULT_SAMPLE_SIZE));
        assertEquals(9, IsolationForest.heightLimit(IsolationForestConfig.DEFAULT_SAMPLE_SIZE + 1));
    }

    @Test
    void configRejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new IsolationForestConfig(0, 256, 1L));
        assertThrows(IllegalArgumentException.class, () -> new IsolationForestConfig(100, 1, 1L));
    }

    private static List<double[]> gaussianCluster(int count, int dimensions) {
        Random random = new Random(DATA_SEED);
        List<double[]> points = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double[] point = new double[dimensions];
            for (int d = 0; d < dimensions; d++) {
                point[d] = random.nextGaussian();
            }
            points.add(point);
        }
        return points;
    }

    private static double[] scores(IsolationForest forest, List<double[]> points) {
        return points.stream().mapToDouble(forest::score).toArray();
    }
}
