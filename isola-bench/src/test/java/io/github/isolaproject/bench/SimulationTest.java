// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SimulationTest {

    private static final Instant T0 = Instant.parse("2026-01-05T00:00:00Z");

    private static Session session(int id, int... seconds) {
        List<TimedCall> calls = new ArrayList<>();
        for (int second : seconds) {
            calls.add(new TimedCall(T0.plusSeconds(second), HttpCall.get("/s" + id + "/" + second, "192.0.2." + (id + 1))));
        }
        return new Session(id, SessionKind.CUSTOMER, calls);
    }

    @Test
    void interleavesCallsInTimeOrderAndRecordsTheFirstFlag() {
        List<String> sent = new ArrayList<>();
        Transport transport = (session, at, call) -> {
            sent.add(call.path());
            boolean flag = call.path().equals("/s1/3") || call.path().equals("/s1/4");
            return new CallResult(200, flag, flag ? "guard rule request-flood: x" : null);
        };

        List<SessionOutcome> outcomes = Simulation.run(List.of(session(0, 1, 5), session(1, 1, 3, 4)), transport);

        assertThat(sent).containsExactly("/s0/1", "/s1/1", "/s1/3", "/s1/4", "/s0/5");
        assertThat(outcomes.get(0).flagged()).isFalse();
        assertThat(outcomes.get(1).firstFlag()).isEqualTo(1);
        assertThat(outcomes.get(1).flaggedCalls()).isEqualTo(2);
        assertThat(BenchmarkReport.source(outcomes.get(1).firstReason())).isEqualTo("guard request-flood");
    }
}
