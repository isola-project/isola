// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.isolaproject.demo.DemoData;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class TrafficGeneratorTest {

    private static final Scenario SMALL = Scenario.defaults().scaled(0.1);

    @Test
    void sameSeedSameTraffic() {
        assertThat(TrafficGenerator.generate(SMALL)).isEqualTo(TrafficGenerator.generate(SMALL));
    }

    @Test
    void generatesEveryKindWithTheConfiguredAttackCounts() {
        Map<SessionKind, Long> counts = TrafficGenerator.generate(SMALL).stream()
                .collect(Collectors.groupingBy(Session::kind, Collectors.counting()));

        assertThat(counts.keySet()).containsExactlyInAnyOrder(SessionKind.values());
        assertThat(counts.get(SessionKind.ENUMERATION)).isEqualTo(SMALL.gatedAttacksPerClass());
        assertThat(counts.get(SessionKind.SEARCH_FLOOD) + counts.get(SessionKind.OVERSIZED_REPORTS))
                .isEqualTo(SMALL.gatedAttacksPerClass());
        assertThat(counts.get(SessionKind.SCRAPING_SLOW)).isEqualTo(SMALL.slowAttacksPerKind());
    }

    @Test
    void attacksStartInTheEvaluationWindowAndNormalTrafficCoversTheRun() {
        List<Session> sessions = TrafficGenerator.generate(SMALL);

        assertThat(sessions).filteredOn(session -> session.kind().isAttack())
                .allSatisfy(session -> assertThat(session.start()).isAfterOrEqualTo(SMALL.evaluationStartTime())
                        .isBefore(SMALL.end()));
        assertThat(sessions).filteredOn(session -> !session.kind().isAttack())
                .anySatisfy(session -> assertThat(session.start()).isBefore(SMALL.evaluationStartTime()))
                .allSatisfy(session -> assertThat(session.start()).isBefore(SMALL.end()));
    }

    @Test
    void normalCustomersNeverUseAttackerAccounts() {
        List<String> customers = DemoData.customers();
        Set<String> attackers = Set.copyOf(customers.subList(customers.size() - TrafficGenerator.ATTACKER_ACCOUNTS,
                customers.size()));

        assertThat(TrafficGenerator.generate(SMALL)).filteredOn(session -> session.kind() == SessionKind.CUSTOMER)
                .flatMap(session -> session.calls().stream().map(TimedCall::call).filter(HttpCall::isLogin).toList())
                .allSatisfy(login -> assertThat(attackers).doesNotContain(login.params().get("username")));
    }

    @Test
    void fastStuffingUsesOneIpAndRotatingStuffingMany() {
        Function<Session, Long> distinctIps = session -> session.calls().stream()
                .map(call -> call.call().clientIp()).distinct().count();
        List<Session> sessions = TrafficGenerator.generate(SMALL);

        assertThat(sessions).filteredOn(session -> session.kind() == SessionKind.CREDENTIAL_STUFFING)
                .allSatisfy(session -> assertThat(distinctIps.apply(session)).isEqualTo(1));
        assertThat(sessions).filteredOn(session -> session.kind() == SessionKind.CREDENTIAL_STUFFING_ROTATING)
                .allSatisfy(session -> assertThat(distinctIps.apply(session)).isGreaterThan(10));
    }
}
