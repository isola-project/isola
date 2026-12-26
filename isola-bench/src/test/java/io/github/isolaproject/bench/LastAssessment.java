// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import io.github.isolaproject.core.RequestEvent;
import io.github.isolaproject.core.ThreatAssessment;
import io.github.isolaproject.spring.boot.autoconfigure.AssessmentListener;

/** Remembers the latest assessment; the replay is single-threaded and resets it per call. */
final class LastAssessment implements AssessmentListener {

    private volatile ThreatAssessment last;

    @Override
    public void onAssessment(RequestEvent incoming, ThreatAssessment assessment) {
        last = assessment;
    }

    ThreatAssessment take() {
        ThreatAssessment assessment = last;
        last = null;
        return assessment;
    }
}
