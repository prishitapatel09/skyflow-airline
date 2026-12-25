package com.skyflow.api.email;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/**
 * Moves notes from the outbox (Postgres) into RabbitMQ.
 *
 * A note is marked "published" only after RabbitMQ CONFIRMS it has stored the message
 * (publisher confirms). If RabbitMQ is down, nothing is marked, the transaction rolls back,
 * and the notes simply wait for the next try. If we crash after publishing but before
 * marking, the note is published again later: the worker recognises the repeat.
 */
@Component
public class OutboxRelay {

    static final int BATCH_SIZE = 50;

    private final EmailOutbox outbox;
    private final RabbitTemplate rabbit;
    private final Clock clock;

    public OutboxRelay(EmailOutbox outbox, RabbitTemplate rabbit, Clock clock) {
        this.outbox = outbox;
        this.rabbit = rabbit;
        this.clock = clock;
    }

    /** @return how many notes were published */
    @Transactional
    public int publishPending() {
        List<EmailOutbox.Pending> pending = outbox.lockUnpublished(BATCH_SIZE);
        if (pending.isEmpty()) {
            return 0;
        }
        rabbit.invoke(channel -> {
            for (EmailOutbox.Pending note : pending) {
                channel.convertAndSend(EmailQueues.EXCHANGE, EmailQueues.ROUTING_KEY,
                        new EmailMessage(note.id(), note.kind(), note.bookingReference()));
            }
            channel.waitForConfirmsOrDie(5_000); // throws unless RabbitMQ stored every one
            return null;
        });
        pending.forEach(note -> outbox.markPublished(note.id(), clock.instant()));
        return pending.size();
    }
}
