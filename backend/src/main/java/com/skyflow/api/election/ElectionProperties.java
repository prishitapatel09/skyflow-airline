package com.skyflow.api.election;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

/**
 * skyflow.election.* in application.properties.
 *
 * @param nodeId     this copy's name, different for every copy
 * @param peers      the other copies, as host:port. Empty = I'm alone, so I'm always the leader.
 *                   May include this copy itself (it is removed), so all copies can get the same list
 * @param heartbeat  how often the leader says "I'm alive"
 * @param minTimeout how long a leader may be silent before the others replace it
 * @param maxTimeout every copy waits a random time between min and max, so they
 *                   don't all ask for votes at the same moment
 */
@ConfigurationProperties("skyflow.election")
public record ElectionProperties(
        @DefaultValue("local") String nodeId,
        @DefaultValue List<String> peers,
        @DefaultValue("1s") Duration heartbeat,
        @DefaultValue("3s") Duration minTimeout,
        @DefaultValue("5s") Duration maxTimeout) {

    public ElectionProperties {
        if (minTimeout.compareTo(heartbeat.multipliedBy(2)) < 0 || maxTimeout.compareTo(minTimeout) <= 0) {
            throw new IllegalArgumentException("skyflow.election: need 2 x heartbeat <= min-timeout < max-timeout");
        }
        // Counting myself as a peer would make the majority too big
        peers = peers.stream().filter(peer -> !hostName(peer).equals(nodeId)).toList();
    }

    /** backend-0.backend-peers:9090 -> backend-0 */
    private static String hostName(String peer) {
        return peer.split("[.:]", 2)[0];
    }
}
