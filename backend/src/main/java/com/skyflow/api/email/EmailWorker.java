package com.skyflow.api.email;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * The consumer: RabbitMQ hands it one message at a time from the queue.
 *
 * If sending fails (mail server down...), the exception makes Spring retry it
 * (2 s, 6 s, 18 s later). After the last try it's rejected, and RabbitMQ moves it to
 * the "skyflow.email.failed" queue instead of losing it or retrying forever.
 */
@Component
class EmailWorker {

    private final BookingEmails emails;

    EmailWorker(BookingEmails emails) {
        this.emails = emails;
    }

    @RabbitListener(queues = EmailQueues.QUEUE)
    void onMessage(EmailMessage message) {
        emails.send(message.outboxId());
    }
}
