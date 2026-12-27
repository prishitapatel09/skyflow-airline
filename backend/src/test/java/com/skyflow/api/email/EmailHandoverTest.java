package com.skyflow.api.email;

import com.skyflow.api.IntegrationTest;
import com.skyflow.api.booking.BookingService;
import com.skyflow.proto.booking.v1.BookingEmail;
import com.skyflow.proto.booking.v1.BookingEmailServiceGrpc;
import com.skyflow.proto.booking.v1.BookingEmailServiceGrpc.BookingEmailServiceBlockingStub;
import com.skyflow.proto.booking.v1.GetBookingEmailRequest;
import com.skyflow.proto.booking.v1.MarkEmailSentRequest;
import io.grpc.Grpc;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.grpc.server.lifecycle.GrpcServerLifecycle;
import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The backend's half of an email: booking change -> outbox -> relay -> RabbitMQ, and the
 * gRPC answers for the email service. Real RabbitMQ, real gRPC over the network.
 * (The other half, message -> email, is tested in email-service/.)
 */
class EmailHandoverTest extends IntegrationTest {

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private GrpcServerLifecycle grpcServer;

    private ManagedChannel channel;
    private BookingEmailServiceBlockingStub grpc;

    @BeforeEach
    void connect() {
        String address = "localhost:" + grpcServer.getPort();
        channel = Grpc.newChannelBuilder(address, InsecureChannelCredentials.create()).build();
        grpc = BookingEmailServiceGrpc.newBlockingStub(channel);
    }

    @AfterEach
    void disconnect() {
        channel.shutdownNow();
    }

    private int notes() {
        return jdbc.queryForObject("SELECT count(*) FROM email_outbox", Integer.class);
    }

    private long noteId(String reference, EmailKind kind) {
        return jdbc.queryForObject("""
                SELECT o.id FROM email_outbox o JOIN bookings b ON b.id = o.booking_id
                WHERE b.reference = ? AND o.kind = ?""", Long.class, reference, kind.name());
    }

    private BookingEmail ask(long outboxId) {
        return grpc.getBookingEmail(GetBookingEmailRequest.newBuilder().setOutboxId(outboxId).build());
    }

    private void cancel(String reference) throws Exception {
        mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lastName\": \"Patel\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void payingPutsOneMessageInTheQueue() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");

        // The booking is confirmed and the note saved with it; RabbitMQ knows nothing yet
        assertThat(notes()).isEqualTo(1);
        assertThat(rabbit.receive(EmailQueues.QUEUE)).isNull();

        assertThat(relay.publishPending()).isEqualTo(1);

        Message message = rabbit.receive(EmailQueues.QUEUE, 5_000);
        long id = noteId(reference, EmailKind.BOOKING_CONFIRMED);
        assertThat(new String(message.getBody(), StandardCharsets.UTF_8)).contains("\"outboxId\":" + id);
        assertThat(relay.publishPending()).isZero(); // already marked published
    }

    @Test
    void theEmailServiceGetsEverythingItNeedsOverGrpc() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");

        BookingEmail email = ask(noteId(reference, EmailKind.BOOKING_CONFIRMED));

        assertThat(email.getKind()).isEqualTo(com.skyflow.proto.booking.v1.EmailKind.EMAIL_KIND_BOOKING_CONFIRMED);
        assertThat(email.getAlreadySent()).isFalse();
        assertThat(email.getTo()).isEqualTo("prishita@example.com");
        assertThat(email.getBookingReference()).isEqualTo(reference);
        assertThat(email.getPassengersList()).extracting(p -> p.getFirstName() + " " + p.getLastName())
                .containsExactly("Prishita Patel", "Asha Patel");
        assertThat(email.getTotalCents()).isEqualTo(57_800);
        assertThat(email.getFlightNumber()).isEqualTo("SF101");
        assertThat(email.getOrigin().getTimeZone()).isEqualTo("America/New_York");
        assertThat(email.getDestination().getCity()).isEqualTo("Los Angeles");
        assertThat(email.getDepartureTime().getSeconds()).isEqualTo(Instant.parse("2027-01-10T13:00:00Z").getEpochSecond());
    }

    @Test
    void anEmailMarkedAsSentIsReportedAsSent() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");
        long id = noteId(reference, EmailKind.BOOKING_CONFIRMED);

        MarkEmailSentRequest sent = MarkEmailSentRequest.newBuilder().setOutboxId(id).build();
        grpc.markEmailSent(sent);
        grpc.markEmailSent(sent); // harmless

        assertThat(ask(id).getAlreadySent()).isTrue();
    }

    @Test
    void anUnknownNoteIsNotFound() {
        assertThatThrownBy(() -> ask(999_999)).isInstanceOfSatisfying(StatusRuntimeException.class,
                e -> assertThat(e.getStatus().getCode()).isEqualTo(Status.Code.NOT_FOUND));
    }

    @Test
    void cancellingAPaidBookingAddsACancellationEmail() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");

        cancel(reference);

        assertThat(relay.publishPending()).isEqualTo(2);
        assertThat(ask(noteId(reference, EmailKind.BOOKING_CANCELLED)).getKind())
                .isEqualTo(com.skyflow.proto.booking.v1.EmailKind.EMAIL_KIND_BOOKING_CANCELLED);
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
}
