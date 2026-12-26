// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.engine;

import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.forest.IsolationForest;
import io.github.isolaproject.core.window.EndpointStats;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Lifecycle of one endpoint group: learning until both gates pass, then shadow mode with a model
 * that is calibrated from its first shadow scores and retrained on a schedule.
 *
 * <p>The model is published through a volatile field, so scoring never takes the lock; recording
 * samples and lifecycle changes are synchronized.
 */
final class EndpointGroupState {

    /** After a failed training run, wait this long before trying again. */
    static final Duration TRAINING_RETRY_BACKOFF = Duration.ofMinutes(10);

    /**
     * A retrained model keeps the previous threshold unless that threshold flags more than this
     * many times the expected share ({@code 1 - flagQuantile}) of the new model's calibration
     * scores. Recalibrating on every retrain would let attacks in the calibration window raise
     * the threshold to their own level.
     */
    static final double DRIFT_FACTOR = 10.0;

    private static final Logger LOG = LogManager.getLogger(EndpointGroupState.class);

    private final String name;
    private final EngineConfig config;
    private final Instant learningSince;
    private final EndpointStats stats = new EndpointStats();
    private final TrainingReservoir reservoir;

    private volatile Model model;
    private ScoreCalibrator calibrator;
    private long samples;
    private boolean training;
    private Instant nextTrainingAttempt;

    EndpointGroupState(String name, EngineConfig config, Instant firstSeen) {
        this.name = name;
        this.config = config;
        this.learningSince = firstSeen;
        this.nextTrainingAttempt = firstSeen;
        this.reservoir = new TrainingReservoir(config.trainingSampleCapacity(), config.forest().seed() ^ name.hashCode());
    }

    String name() {
        return name;
    }

    EndpointStats stats() {
        return stats;
    }

    /**
     * The model scoring this group, or {@code null} while learning.
     *
     * @return the current model
     */
    Model model() {
        return model;
    }

    static Mode modeOf(Model current) {
        return current == null ? Mode.LEARNING : Mode.SHADOW;
    }

    /** Adds the feature vector of a request that was not flagged to the training sample. */
    synchronized void recordNormal(double[] features) {
        samples++;
        reservoir.add(features);
    }

    /**
     * Feeds a shadow score to the calibrator. Pass only scores of requests that no rule flagged.
     * Once enough scores are in, a first model gets its threshold; a retrained model keeps the
     * carried threshold unless it shows drift (see {@link #DRIFT_FACTOR}).
     */
    synchronized void recordShadowScore(double score) {
        if (calibrator == null || !calibrator.add(score)) {
            return;
        }
        ScoreCalibrator full = calibrator;
        calibrator = null;
        double carried = model.threshold();
        double calibrated = full.threshold();
        if (Double.isNaN(carried)) {
            model = model.withThreshold(calibrated);
            LOG.info("Flag threshold calibrated: endpointGroup={}, threshold={}", name, calibrated);
            return;
        }
        double share = full.shareAbove(carried);
        if (share > DRIFT_FACTOR * (1.0 - config.flagQuantile())) {
            model = model.withThreshold(calibrated);
            LOG.warn("Score drift after retraining; threshold recalibrated: endpointGroup={}, previous={},"
                    + " threshold={}, shareAbovePrevious={}", name, carried, calibrated, share);
        } else {
            LOG.info("Retrained model keeps the flag threshold: endpointGroup={}, threshold={},"
                    + " shareAbove={}", name, carried, share);
        }
    }

    /**
     * Claims the training sample if a training run is due: the learning gates have passed, or the
     * model is older than the retrain interval. Only one run is in flight at a time.
     *
     * @param now current event time
     * @return the vectors to train on, or {@code null} if no run is due
     */
    synchronized List<double[]> claimTrainingSample(Instant now) {
        if (training || now.isBefore(nextTrainingAttempt)) {
            return null;
        }
        Model current = model;
        boolean due = current == null
                ? !now.isBefore(learningSince.plus(config.minLearningDuration())) && samples >= config.minLearningSamples()
                : !now.isBefore(current.trainedAt().plus(config.retrainInterval()));
        if (!due || reservoir.size() < config.forest().sampleSize()) {
            return null;
        }
        training = true;
        return reservoir.snapshot();
    }

    /**
     * Installs a newly trained model and starts calibrating it. A retrained model keeps the
     * previous threshold until its own calibration completes, so flagging does not pause.
     */
    synchronized void publish(IsolationForest forest, FeatureBaseline baseline, Instant trainedAt, int trainingSize) {
        Model previous = model;
        double carriedThreshold = previous == null ? Double.NaN : previous.threshold();
        model = new Model(forest, baseline, carriedThreshold, trainedAt);
        calibrator = new ScoreCalibrator(config.calibrationScores(), config.flagQuantile());
        reservoir.reset();
        training = false;
        if (previous == null) {
            LOG.info("Endpoint group entered shadow mode: endpointGroup={}, trainingSamples={}", name, trainingSize);
        } else {
            LOG.info("Endpoint group retrained: endpointGroup={}, trainingSamples={}", name, trainingSize);
        }
    }

    synchronized void trainingFailed(Instant now) {
        training = false;
        nextTrainingAttempt = now.plus(TRAINING_RETRY_BACKOFF);
    }

    synchronized GroupStatus status() {
        Model current = model;
        return new GroupStatus(name, modeOf(current), samples, learningSince,
                current == null ? null : current.trainedAt(),
                current == null ? Double.NaN : current.threshold());
    }

    /**
     * A trained forest with its explanation baseline and flag threshold.
     *
     * @param forest    the detector
     * @param baseline  per-feature median and spread of the training sample
     * @param threshold flag threshold, or {@link Double#NaN} until calibrated
     * @param trainedAt event time of the training run
     */
    record Model(IsolationForest forest, FeatureBaseline baseline, double threshold, Instant trainedAt) {

        /**
         * Strictly above the threshold: when traffic is very regular, many scores tie with the
         * calibrated quantile, and those typical requests must not be flagged.
         */
        boolean flags(double score) {
            return !Double.isNaN(threshold) && score > threshold;
        }

        Model withThreshold(double newThreshold) {
            return new Model(forest, baseline, newThreshold, trainedAt);
        }
    }
}
