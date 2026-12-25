package com.skyflow.api.email;

import com.skyflow.api.booking.Booking;
import com.skyflow.api.booking.BookingRepository;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** Sends the email for one outbox note, exactly once (as far as it's up to us). */
@Service
public class BookingEmails {

    private static final Logger log = LoggerFactory.getLogger(BookingEmails.class);

    private final EmailOutbox outbox;
    private final BookingRepository bookings;
    private final JavaMailSender mail;
    private final EmailProperties properties;
    private final Clock clock;

    public BookingEmails(EmailOutbox outbox, BookingRepository bookings, JavaMailSender mail,
                         EmailProperties properties, Clock clock) {
        this.outbox = outbox;
        this.bookings = bookings;
        this.mail = mail;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Lock the note, skip it if it was already sent (RabbitMQ delivers "at least once",
     * so the same message can arrive twice), else send and mark it sent.
     *
     * The one gap left: if we crash AFTER the mail server took the email but BEFORE the
     * commit, it's sent again on the next delivery. Email has no "idempotency key", so
     * a rare duplicate is the price; a lost email would be worse.
     */
    @Transactional
    public void send(long outboxId) {
        EmailOutbox.Note note = outbox.lock(outboxId)
                // No such note: retrying can't help, so straight to the failed queue
                .orElseThrow(() -> new AmqpRejectAndDontRequeueException("No email note " + outboxId));
        if (note.alreadySent()) {
            log.info("Email note {} was already sent: ignoring the repeated message", outboxId);
            return;
        }
        Booking booking = bookings.findByReferenceWithDetails(note.bookingReference())
                .orElseThrow(() -> new AmqpRejectAndDontRequeueException("No booking " + note.bookingReference()));

        EmailContent email = switch (note.kind()) {
            case BOOKING_CONFIRMED -> BookingEmailTemplates.confirmation(booking, properties.siteUrl());
            case BOOKING_CANCELLED -> BookingEmailTemplates.cancellation(booking);
        };
        mail.send(toMime(booking.getContactEmail(), email)); // throws if the mail server fails: RabbitMQ retries
        outbox.markSent(outboxId, clock.instant());
        log.info("Sent {} email for booking {}", note.kind(), booking.getReference());
    }

    private MimeMessage toMime(String to, EmailContent email) {
        MimeMessage message = mail.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(properties.from());
            helper.setTo(to);
            helper.setSubject(email.subject());
            helper.setText(email.text(), email.html()); // plain text + HTML in one email
        } catch (MessagingException e) {
            throw new IllegalStateException("Could not build the email", e);
        }
        return message;
    }
}
