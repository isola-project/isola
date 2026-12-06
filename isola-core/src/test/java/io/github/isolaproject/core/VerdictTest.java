// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class VerdictTest {

    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVICE_UNAVAILABLE = 503;
    private static final int OK = 200;

    @Test
    void blockAcceptsOnlyErrorStatuses() {
        assertDoesNotThrow(() -> new Verdict.Block(TOO_MANY_REQUESTS));
        assertDoesNotThrow(() -> new Verdict.Block(SERVICE_UNAVAILABLE));
        assertThrows(IllegalArgumentException.class, () -> new Verdict.Block(OK));
    }

    @Test
    void throttleNeedsAPositiveDelay() {
        assertDoesNotThrow(() -> new Verdict.Throttle(Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> new Verdict.Throttle(Duration.ZERO));
    }

    @Test
    void flagNeedsAReason() {
        assertThrows(IllegalArgumentException.class, () -> new Verdict.Flag(" "));
    }
}
