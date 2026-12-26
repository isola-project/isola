// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import io.github.isolaproject.core.Mode;
import io.github.isolaproject.core.engine.DefaultIsolaEngine;
import io.github.isolaproject.core.engine.GroupStatus;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;

/**
 * Actuator endpoint {@code /actuator/isola}: the mode, learning progress and flag threshold of
 * every endpoint group, so operators can see when a group is ready to leave shadow mode. It
 * reports no identities, IPs or object IDs.
 */
@Endpoint(id = IsolaEndpoint.ID)
public class IsolaEndpoint {

    /** Endpoint ID. */
    public static final String ID = "isola";

    private final DefaultIsolaEngine engine;

    /**
     * Creates the endpoint.
     *
     * @param engine the engine to report on
     */
    public IsolaEndpoint(DefaultIsolaEngine engine) {
        this.engine = Objects.requireNonNull(engine, "engine");
    }

    /**
     * Reports the engine's state.
     *
     * @return feature names and per-group status
     */
    @ReadOperation
    public IsolaDescriptor isola() {
        List<EndpointGroupDescriptor> groups = engine.status().stream().map(EndpointGroupDescriptor::of).toList();
        return new IsolaDescriptor(engine.featureNames(), groups);
    }

    /**
     * The engine's state.
     *
     * @param features       feature names, in vector order
     * @param endpointGroups status of each endpoint group, sorted by name
     */
    public record IsolaDescriptor(List<String> features, List<EndpointGroupDescriptor> endpointGroups) {
    }

    /**
     * One endpoint group.
     *
     * @param endpointGroup  name, for example {@code GET /accounts/{id}}
     * @param mode           current mode
     * @param samples        normal requests learned since the group started learning
     * @param learningSince  when the group started learning
     * @param modelTrainedAt when the current model was trained, or {@code null} while learning
     * @param flagThreshold  calibrated flag threshold, or {@code null} until calibration completes
     */
    public record EndpointGroupDescriptor(String endpointGroup, Mode mode, long samples, Instant learningSince,
            Instant modelTrainedAt, Double flagThreshold) {

        static EndpointGroupDescriptor of(GroupStatus status) {
            return new EndpointGroupDescriptor(status.endpointGroup(), status.mode(), status.samples(),
                    status.learningSince(), status.modelTrainedAt(),
                    status.calibrated() ? status.flagThreshold() : null);
        }
    }
}
