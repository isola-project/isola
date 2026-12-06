// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.forest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Reads the text fixtures written by {@code training/export_sklearn_fixtures.py}. The format is
 * line-based so the tests need no JSON library: a keyword, then space-separated values; lines
 * starting with {@code #} are comments.
 */
final class SklearnFixtures {

    static final String SCORING_FIXTURE = "/fixtures/sklearn-scoring-parity.txt";
    static final String TRAINING_FIXTURE = "/fixtures/sklearn-training-parity.txt";

    private static final int SUPPORTED_VERSION = 1;
    private static final String COMMENT = "#";
    private static final String SEPARATOR = " ";
    private static final int LEAF_MARKER = -1;

    // Column positions within a "node" line: node feature threshold left right depth samples
    private static final int NODE_FEATURE = 1;
    private static final int NODE_THRESHOLD = 2;
    private static final int NODE_LEFT = 3;
    private static final int NODE_RIGHT = 4;
    private static final int NODE_DEPTH = 5;
    private static final int NODE_SAMPLES = 6;
    private static final int VALUES_AFTER_KEYWORD = 1;
    private static final int VALUES_AFTER_LABEL = 2;

    record ScoringFixture(IsolationForest forest, List<double[]> points, double[] expectedScores) {
    }

    record TrainingFixture(
            List<double[]> training, List<double[]> test, int[] labels, double referenceMeanAuroc, int seedCount) {
    }

    private SklearnFixtures() {
    }

    static ScoringFixture scoring() {
        LineReader in = open(SCORING_FIXTURE, "isola-sklearn-scoring");
        int features = in.intValue("features");
        int sampleSize = in.intValue("sample_size");
        int treeCount = in.intValue("trees");
        List<IsolationTree> trees = new ArrayList<>(treeCount);
        for (int t = 0; t < treeCount; t++) {
            trees.add(readTree(in));
        }
        int pointCount = in.intValue("points");
        List<double[]> points = new ArrayList<>(pointCount);
        double[] expected = new double[pointCount];
        for (int p = 0; p < pointCount; p++) {
            double[] values = in.doubles("point", VALUES_AFTER_KEYWORD);
            points.add(Arrays.copyOf(values, features));
            expected[p] = values[features];
        }
        return new ScoringFixture(IsolationForest.fromTrees(trees, features, sampleSize), points, expected);
    }

    static TrainingFixture training() {
        LineReader in = open(TRAINING_FIXTURE, "isola-sklearn-training");
        in.intValue("features");
        double referenceAuroc = in.doubleValue("sklearn_mean_auroc");
        int seeds = in.intValue("seeds");
        int trainCount = in.intValue("train");
        List<double[]> training = new ArrayList<>(trainCount);
        for (int i = 0; i < trainCount; i++) {
            training.add(in.doubles("x", VALUES_AFTER_KEYWORD));
        }
        int testCount = in.intValue("test");
        List<double[]> test = new ArrayList<>(testCount);
        int[] labels = new int[testCount];
        for (int i = 0; i < testCount; i++) {
            String[] parts = in.next("y");
            labels[i] = Integer.parseInt(parts[1]);
            test.add(parseDoubles(parts, VALUES_AFTER_LABEL));
        }
        return new TrainingFixture(training, test, labels, referenceAuroc, seeds);
    }

    private static IsolationTree readTree(LineReader in) {
        int nodeCount = in.intValue("tree");
        int[] feature = new int[nodeCount];
        double[] threshold = new double[nodeCount];
        int[] left = new int[nodeCount];
        int[] right = new int[nodeCount];
        double[] leafPathLength = new double[nodeCount];
        for (int node = 0; node < nodeCount; node++) {
            String[] parts = in.next("node");
            feature[node] = Integer.parseInt(parts[NODE_FEATURE]);
            threshold[node] = Double.parseDouble(parts[NODE_THRESHOLD]);
            left[node] = Integer.parseInt(parts[NODE_LEFT]);
            right[node] = Integer.parseInt(parts[NODE_RIGHT]);
            if (feature[node] == LEAF_MARKER) {
                feature[node] = IsolationTree.LEAF;
                // Isola computes depth + c(n) itself, so this also checks AveragePathLength.
                leafPathLength[node] = Integer.parseInt(parts[NODE_DEPTH])
                        + AveragePathLength.of(Long.parseLong(parts[NODE_SAMPLES]));
            }
        }
        return new IsolationTree(feature, threshold, left, right, leafPathLength);
    }

    private static LineReader open(String resource, String header) {
        InputStream stream = Objects.requireNonNull(
                SklearnFixtures.class.getResourceAsStream(resource), "missing fixture " + resource);
        LineReader in = new LineReader(new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)));
        int version = in.intValue(header);
        if (version != SUPPORTED_VERSION) {
            throw new IllegalStateException("unsupported fixture version " + version + " in " + resource);
        }
        return in;
    }

    private static double[] parseDoubles(String[] parts, int from) {
        double[] values = new double[parts.length - from];
        for (int i = from; i < parts.length; i++) {
            values[i - from] = Double.parseDouble(parts[i]);
        }
        return values;
    }

    /** Minimal reader that skips comments and checks each line's keyword. */
    private static final class LineReader {

        private final BufferedReader reader;

        LineReader(BufferedReader reader) {
            this.reader = reader;
        }

        String[] next(String keyword) {
            try {
                String line = reader.readLine();
                while (line != null && (line.isBlank() || line.startsWith(COMMENT))) {
                    line = reader.readLine();
                }
                if (line == null) {
                    throw new IllegalStateException("fixture ended, expected '" + keyword + "'");
                }
                String[] parts = line.trim().split(SEPARATOR);
                if (!parts[0].equals(keyword)) {
                    throw new IllegalStateException("expected '" + keyword + "' but found: " + line);
                }
                return parts;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        int intValue(String keyword) {
            return Integer.parseInt(next(keyword)[1]);
        }

        double doubleValue(String keyword) {
            return Double.parseDouble(next(keyword)[1]);
        }

        double[] doubles(String keyword, int from) {
            return parseDoubles(next(keyword), from);
        }
    }
}
