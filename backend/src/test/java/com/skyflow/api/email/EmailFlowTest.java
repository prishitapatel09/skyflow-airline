package com.skyflow.api.email;

import com.skyflow.api.IntegrationTest;
import com.skyflow.api.MailpitContainer.Email;
import com.skyflow.api.booking.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole email path for real: booking change -> outbox -> relay -> RabbitMQ -> worker
 * -> SMTP -> Mailpit inbox. Emails arrive in the background, so the test waits for them
 * (Awaitility) instead of expecting them instantly.
 */
class EmailFlowTest extends IntegrationTest {

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private BookingService bookingService;

    private int notes() {
        return jdbc.queryForObject("SELECT count(*) FROM email_outbox", Integer.class);
    }

    private long noteId(String reference, EmailKind kind) {
        return jdbc.queryForObject("""
                SELECT o.id FROM email_outbox o JOIN bookings b ON b.id = o.booking_id
                WHERE b.reference = ? AND o.kind = ?""", Long.class, reference, kind.name());
    }

    private List<Email> waitForEmails(int count) {
        await().atMost(Duration.ofSeconds(10)).until(() -> mailpit.inbox().size() >= count);
        return mailpit.inbox();
    }

    private void cancel(String reference) throws Exception {
        mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lastName\": \"Patel\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void payingSendsOneConfirmationEmail() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");

        // The booking is confirmed and the note saved with it; nothing has been sent yet
        assertThat(notes()).isEqualTo(1);
        assertThat(mailpit.inbox()).isEmpty();

        assertThat(relay.publishPending()).isEqualTo(1);

        Email email = waitForEmails(1).getFirst();
        assertThat(email.to()).isEqualTo("prishita@example.com");
        assertThat(email.subject()).isEqualTo("Booking " + reference + " confirmed: Boston → Los Angeles on Sun, Jan 10, 2027");
        assertThat(email.text())
                .contains("Prishita Patel, Asha Patel")
                .contains("$578.00")
                .contains("Sun, Jan 10, 2027 at 8:00 AM (Boston time)")
                .contains("http://localhost:5173/manage");
        assertThat(email.html()).contains(reference);
        await().atMost(Duration.ofSeconds(5)).until(() -> jdbc.queryForObject(
                "SELECT sent_at IS NOT NULL FROM email_outbox", Boolean.class));
    }

    @Test
    void theRelayPublishesEachNoteOnce() throws Exception {
        payFor(holdTwoSeats("SF101"), "Patel");

        assertThat(relay.publishPending()).isEqualTo(1);
        assertThat(relay.publishPending()).isZero(); // already marked published

        waitForEmails(1);
    }

    @Test
    void aRepeatedMessageDoesNotSendASecondEmail() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");
        relay.publishPending();
        waitForEmails(1);

        // RabbitMQ delivers "at least once": simulate the same message arriving again
        long id = noteId(reference, EmailKind.BOOKING_CONFIRMED);
        rabbit.convertAndSend(EmailQueues.EXCHANGE, EmailQueues.ROUTING_KEY,
                new EmailMessage(id, EmailKind.BOOKING_CONFIRMED, reference));

        // Give the worker time to (wrongly) send it, and check it never does
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).until(() -> mailpit.inbox().size() == 1);
    }

    @Test
    void cancellingAPaidBookingSendsACancellationEmail() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");
        relay.publishPending();
        waitForEmails(1);

        cancel(reference);
        relay.publishPending();

        assertThat(waitForEmails(2)).extracting(Email::subject)
                .contains("Booking " + reference + " cancelled: $578.00 refunded");
    }

    @Test
    void anUnpaidHoldThatIsCancelledGetsNoEmail() throws Exception {
        cancel(holdTwoSeats("SF101"));

        assertThat(notes()).isZero();
    }

    @Test
    void aLatePaymentThatIsRefundedGetsNoConfirmation() throws Exception {
        String reference = holdTwoSeats("SF101");
        startPayment(reference, "Patel");
        moveDeadlineIntoThePast(reference);
        bookingService.expireOverdueHolds(100);
        sendStripeEvent(paymentSucceeded("evt_late", "pi_test_" + reference, reference, 57800))
                .andExpect(status().isOk());

        assertThat(notes()).isZero();
    }

    @Test
    void aMessageThatKeepsFailingEndsUpInTheFailedQueue() {
        // A message no retry can fix (its note doesn't exist)
        rabbit.convertAndSend(EmailQueues.EXCHANGE, EmailQueues.ROUTING_KEY,
                new EmailMessage(999_999, EmailKind.BOOKING_CONFIRMED, "NOPE42"));

        await().atMost(Duration.ofSeconds(10)).until(() ->
                rabbitAdmin.getQueueInfo(EmailQueues.FAILED_QUEUE).getMessageCount() == 1);
        assertThat(mailpit.inbox()).isEmpty();
    }
}
