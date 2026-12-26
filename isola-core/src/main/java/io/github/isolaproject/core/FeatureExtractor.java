// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import java.util.List;

/**
 * Turns a caller's recent behavior into numeric features. The engine calls {@link #extract} before
 * the handler, from history only, and {@link #observe} after the response, so status codes and
 * response sizes feed the next assessment.
 *
 * <p>Implementations are stateless and thread-safe; all state lives in the {@link FeatureContext}.
 * Every value they return is finite.
 */
public interface FeatureExtractor {

    /**
     * Names of the features, in the order {@link #extract} returns them. Names are stable keys
     * used in explanations and snapshots, for example {@code requests.10m}.
     *
     * @return one or more names, never changing
     */
    List<String> featureNames();

    /**
     * Computes the features for an incoming request. Must not change the context.
     *
     * @param incoming the request, before the handler runs
     * @param context  windows and endpoint statistics to read
     * @return one finite value per {@link #featureNames()} entry
     */
    double[] extract(RequestEvent incoming, FeatureContext context);

    /**
     * Updates the context with a completed request.
     *
     * @param completed the request, with response details
     * @param context   windows and endpoint statistics to update
     */
    void observe(RequestEvent completed, FeatureContext context);
}
