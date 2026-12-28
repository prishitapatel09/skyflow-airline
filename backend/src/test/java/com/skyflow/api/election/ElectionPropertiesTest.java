package com.skyflow.api.election;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ElectionPropertiesTest {

    /** In Kubernetes all copies get the same list. Counting itself twice would break the majority. */
    @Test
    void removesItselfFromTheListOfPeers() {
        assertThat(peersOf("backend-1", "backend-0.backend-peers:9090", "backend-1.backend-peers:9090", "backend-2.backend-peers:9090"))
                .containsExactly("backend-0.backend-peers:9090", "backend-2.backend-peers:9090");
    }

    @Test
    void keepsPeersWhoseNameOnlyStartsTheSame() {
        assertThat(peersOf("backend-1", "backend-1:9090", "backend-10:9090")).containsExactly("backend-10:9090");
    }

    private static List<String> peersOf(String nodeId, String... peers) {
        return new ElectionProperties(nodeId, List.of(peers),
                Duration.ofSeconds(1), Duration.ofSeconds(3), Duration.ofSeconds(5)).peers();
    }
}
