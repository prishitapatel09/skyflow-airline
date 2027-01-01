package com.skyflow.api.email;

import com.skyflow.api.election.Leadership;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicInteger;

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
    private final EmailOutbox outbox;
    /** For the dashboard: emails that RabbitMQ wouldn't take. 0 = all is well. */
    private final AtomicInteger waiting;

    OutboxRelayJob(OutboxRelay relay, Leadership leadership, EmailOutbox outbox, MeterRegistry registry) {
        this.relay = relay;
        this.leadership = leadership;
        this.outbox = outbox;
        this.waiting = registry.gauge("skyflow.emails.waiting", new AtomicInteger());
    }

    @Scheduled(fixedDelayString = "${skyflow.email.relay.interval:1s}", initialDelayString = "5s")
    void publish() {
        if (!leadership.isLeader()) {
            waiting.set(0); // the leader reports them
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
            waiting.set(0);
        } catch (AmqpException e) {
            waiting.set(outbox.countUnpublished());
            log.warn("RabbitMQ unavailable, emails wait in the outbox: {}", e.getMessage());
        }
    }
}
