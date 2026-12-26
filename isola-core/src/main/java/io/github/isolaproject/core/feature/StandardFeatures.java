// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core.feature;

import io.github.isolaproject.core.FeatureExtractor;
import java.util.List;

/** The v0.1 behavioral features. */
public final class StandardFeatures {

    private StandardFeatures() {
    }

    /**
     * Every v0.1 feature extractor, in a fixed order; the concatenation of their
     * {@link FeatureExtractor#featureNames()} is the feature vector layout.
     *
     * @return the extractors
     */
    public static List<FeatureExtractor> all() {
        return List.of(
                new RequestRateExtractor(),
                new DistinctObjectIdsExtractor(),
                new SequentialIdExtractor(),
                new ErrorRatioExtractor(),
                new FailedLoginExtractor(),
                new DistinctUsernamesExtractor(),
                new ResponseBytesExtractor(),
                new EndpointEntropyExtractor(),
                new InterArrivalExtractor(),
                new RequestSizeExtractor());
    }
}
