package com.skyflow.api.election;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** skyflow_leader = 1 on the leader, 0 on the others. Added up over all copies it must be 1 (Phase 13). */
@Component
class LeaderMetrics {

    LeaderMetrics(MeterRegistry registry, Leadership leadership) {
        Gauge.builder("skyflow.leader", leadership, l -> l.isLeader() ? 1 : 0)
                .description("1 if this copy is the leader")
                .strongReference(true)
                .register(registry);
    }
}
