// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.github.isolaproject.demo.DemoApplication;
import io.github.isolaproject.spring.boot.autoconfigure.IsolaAutoConfiguration;
import io.github.isolaproject.spring.boot.autoconfigure.IsolaProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The CI benchmark gate: replays the default scenario against the demo, in simulated time, and
 * fails if any gated attack class is detected in fewer than 90% of sessions or more than 0.1% of
 * normal sessions are flagged. Writes {@code target/isola-bench/report.md}.
 *
 * <p>Tagged {@code benchmark}: runs only with {@code -Pbench}. Run larger or smaller with
 * {@code -Disola.bench.scale=2}.
 */
@SpringBootTest(classes = {DemoApplication.class, BenchmarkGateTest.Bench.class}, properties = {
    "isola.learning.min-duration=4h",
    "isola.learning.min-samples=400",
    "isola.detection.calibration-scores=400",
    "logging.level.io.github.isolaproject=WARN"
})
// The default prints every request and response of a failing test: about 100,000 here, held in
// memory until the test ends.
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Tag("benchmark")
class BenchmarkGateTest {

    private static final Logger LOG = LogManager.getLogger(BenchmarkGateTest.class);
    private static final String SCALE_PROPERTY = "isola.bench.scale";
    private static final Path REPORT = Path.of("target", "isola-bench", "report.md");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SimulatedClock clock;

    @Autowired
    private LastAssessment assessments;

    @Test
    void meetsTheDetectionTargets() throws IOException {
        Scenario scenario = Scenario.defaults().scaled(Double.parseDouble(System.getProperty(SCALE_PROPERTY, "1")));
        List<Session> sessions = TrafficGenerator.generate(scenario);

        long started = System.nanoTime();
        List<SessionOutcome> outcomes = Simulation.run(sessions, new MockMvcTransport(mvc, clock, assessments));
        long millis = (System.nanoTime() - started) / 1_000_000;

        BenchmarkReport report = new BenchmarkReport(outcomes, scenario.evaluationStartTime());
        String markdown = "# Isola benchmark\n\nScenario: " + scenario + "\n\nReplay took " + millis + " ms.\n\n"
                + report.toMarkdown();
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, markdown, StandardCharsets.UTF_8);
        LOG.warn("Benchmark report ({}):\n{}", REPORT.toAbsolutePath(), markdown);

        assertThat(report.gateFailures()).isEmpty();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Bench {

        @Bean(name = IsolaAutoConfiguration.CLOCK_BEAN_NAME)
        SimulatedClock isolaClock() {
            return new SimulatedClock(Scenario.DEFAULT_START);
        }

        @Bean
        LastAssessment lastAssessment() {
            return new LastAssessment();
        }

        /** Trains on the calling thread, so a replay is deterministic. */
        @Bean
        DefaultIsolaEngine benchEngine(IsolaProperties properties) {
            return DefaultIsolaEngine.builder()
                    .config(properties.toEngineConfig())
                    .trainingExecutor(Runnable::run)
                    .identityKey(new byte[32])
                    .build();
        }
    }
}
