package com.skyflow.email;

import com.skyflow.proto.booking.v1.BookingEmail;
import com.skyflow.proto.booking.v1.BookingEmailServiceGrpc.BookingEmailServiceBlockingStub;
import com.skyflow.proto.booking.v1.GetBookingEmailRequest;
import com.skyflow.proto.booking.v1.MarkEmailSentRequest;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/** Sends the email for one note: once, as far as it's up to us. */
@Service
public class BookingEmails {

    private static final Logger log = LoggerFactory.getLogger(BookingEmails.class);

    private final BookingEmailServiceBlockingStub backend;
    private final JavaMailSender mail;
    private final EmailProperties properties;

    public BookingEmails(BookingEmailServiceBlockingStub backend, JavaMailSender mail, EmailProperties properties) {
        this.backend = backend;
        this.mail = mail;
        this.properties = properties;
    }

    /**
     * Ask for the details, skip the email if it was already sent (RabbitMQ delivers "at least
     * once", so the same message can arrive twice), else send it and tell the backend.
     *
     * The gap that's left: if we crash AFTER the mail server took the email but BEFORE the
     * backend heard about it, a repeated message sends it again. Email has no "idempotency
     * key", so a rare duplicate is the price; a lost email would be worse.
     */
    public void send(long outboxId) {
        BookingEmail booking = fetch(outboxId);
        if (booking.getAlreadySent()) {
            log.info("Email note {} was already sent: ignoring the repeated message", outboxId);
            return;
        }
        EmailContent email = switch (booking.getKind()) {
            case EMAIL_KIND_BOOKING_CONFIRMED -> BookingEmailTemplates.confirmation(booking, properties.siteUrl());
            case EMAIL_KIND_BOOKING_CANCELLED -> BookingEmailTemplates.cancellation(booking);
            // A newer backend may know kinds we don't: retrying can't help, so straight to the failed queue
            case EMAIL_KIND_UNSPECIFIED, UNRECOGNIZED ->
                    throw new AmqpRejectAndDontRequeueException("Unknown kind of email in note " + outboxId);
        };
        if (properties.enabled()) {
            mail.send(toMime(booking.getTo(), email)); // throws if the mail server fails: RabbitMQ retries
            log.info("Sent {} email for booking {}", booking.getKind(), booking.getBookingReference());
        } else {
            log.info("Emails are switched off: {} email for booking {} not sent", booking.getKind(),
                    booking.getBookingReference());
        }
        // Also when switched off: turning emails on later must not send months-old ones
        markSent(outboxId);
    }

    private BookingEmail fetch(long outboxId) {
        try {
            return backend.getBookingEmail(GetBookingEmailRequest.newBuilder().setOutboxId(outboxId).build());
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() == Status.Code.NOT_FOUND) {
                throw new AmqpRejectAndDontRequeueException("No email note " + outboxId, e); // no retry can fix this
            }
            throw e; // backend down or slow: RabbitMQ retries
        }
    }

    /**
     * The email is out, so a failure here must NOT fail the message: the retry would send
     * the same email again. Not marked only matters if RabbitMQ ever repeats this message.
     */
    private void markSent(long outboxId) {
        try {
            backend.markEmailSent(MarkEmailSentRequest.newBuilder().setOutboxId(outboxId).build());
        } catch (StatusRuntimeException e) {
            log.warn("Email note {} was sent, but the backend couldn't be told: {}", outboxId, e.getStatus());
        }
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
