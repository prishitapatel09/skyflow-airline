package com.skyflow.api.email;

import com.skyflow.api.election.Leadership;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the relay every second, on the leader only (see election/). (Integration tests switch this off and call the relay
 * themselves, at exact moments.)
 *
 * Trade-off: polling adds up to ~1 s before an email starts its way. For a confirmation
 * email that's fine, and it's simple and reliable.
 */
@Component
@ConditionalOnProperty(name = "skyflow.email.relay.enabled", havingValue = "true", matchIfMissing = true)
class OutboxRelayJob {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayJob.class);

    private final OutboxRelay relay;
    private final Leadership leadership;

    OutboxRelayJob(OutboxRelay relay, Leadership leadership) {
        this.relay = relay;
        this.leadership = leadership;
    }

    @Scheduled(fixedDelayString = "${skyflow.email.relay.interval:1s}", initialDelayString = "5s")
    void publish() {
        if (!leadership.isLeader()) {
            return;
        }
        try {
            int published;
            do {
                published = relay.publishPending();
                if (published > 0) {
                    log.info("Handed {} email(s) to RabbitMQ", published);
                }
            } while (published == OutboxRelay.BATCH_SIZE);
        } catch (AmqpException e) {
            log.warn("RabbitMQ unavailable, emails wait in the outbox: {}", e.getMessage());
        }
    }
}
