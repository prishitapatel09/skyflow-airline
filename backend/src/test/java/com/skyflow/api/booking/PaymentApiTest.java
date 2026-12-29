package com.skyflow.api.booking;

import com.skyflow.api.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stripe payments: start -> Stripe charges the card -> signed webhook confirms the booking.
 * Two passengers at $289 = $578 = 57800 cents.
 */
class PaymentApiTest extends IntegrationTest {

    private static final long TOTAL_CENTS = 57800;

    @Autowired
    private BookingService bookingService;

    private ResultActions cancel(String reference) throws Exception {
        return mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lastName\": \"Patel\"}"));
    }

    private Instant paidAt(String reference) {
        return jdbc.queryForObject("SELECT paid_at FROM bookings WHERE reference = ?", Instant.class, reference);
    }

    private Instant refundedAt(String reference) {
        return jdbc.queryForObject("SELECT refunded_at FROM bookings WHERE reference = ?", Instant.class, reference);
    }

    private int handledEvents() {
        return jdbc.queryForObject("SELECT count(*) FROM stripe_events", Integer.class);
    }

    // ---- Starting a payment ----

    @Test
    void startingAPaymentGivesTheBrowserWhatStripesCardFormNeeds() throws Exception {
        String reference = holdTwoSeats("SF101");

        startPayment(reference, "patel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientSecret").value("pi_test_" + reference + "_secret_0"))
                .andExpect(jsonPath("$.publishableKey").value("pk_test_fake"))
                .andExpect(jsonPath("$.amountInCents").value(TOTAL_CENTS))
                .andExpect(jsonPath("$.currency").value("usd"));

        assertThat(stripe.amountOf("pi_test_" + reference)).isEqualTo(TOTAL_CENTS); // the SERVER decides the price
        assertThat(statusOf(reference)).isEqualTo("HELD"); // starting to pay is not paying
    }

    @Test
    void startingTwiceReusesTheSamePaymentSoTheCustomerIsNeverChargedTwice() throws Exception {
        String reference = holdTwoSeats("SF101");

        String first = startPayment(reference, "Patel").andReturn().getResponse().getContentAsString();
        String second = startPayment(reference, "Patel").andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(stripe.createKeys).containsExactly("skyflow-payment-" + reference, "skyflow-payment-" + reference);
        assertThat(stripe.distinctPayments()).isEqualTo(1);
    }

    @Test
    void startingNeedsTheRightLastName() throws Exception {
        String reference = holdTwoSeats("SF101");

        startPayment(reference, "Lovelace").andExpect(status().isNotFound());
        startPayment(reference, " ").andExpect(status().isBadRequest());
        assertThat(stripe.createKeys).isEmpty();
    }

    @Test
    void aPaidBookingCannotBePaidAgain() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");

        startPayment(reference, "Patel")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Booking " + reference + " is already paid"));
    }

    // ---- The webhook ----

    @Test
    void theWebhookConfirmsTheBooking() throws Exception {
        String reference = holdTwoSeats("SF101");
        startPayment(reference, "Patel");

        sendStripeEvent(paymentSucceeded("evt_1", "pi_test_" + reference, reference, TOTAL_CENTS))
                .andExpect(status().isOk());

        assertThat(statusOf(reference)).isEqualTo("CONFIRMED");
        assertThat(paidAt(reference)).isNotNull();
        assertThat(refundedAt(reference)).isNull();
        assertThat(seatsLeft("SF101")).isEqualTo(40);
        assertThat(stripe.refunds).isEmpty();
    }

    @Test
    void stripeSendingTheSameEventTwiceIsHandledOnce() throws Exception {
        String reference = holdTwoSeats("SF101");
        startPayment(reference, "Patel");
        String event = paymentSucceeded("evt_dup", "pi_test_" + reference, reference, TOTAL_CENTS);

        sendStripeEvent(event).andExpect(status().isOk());
        Instant firstPaidAt = paidAt(reference);
        sendStripeEvent(event).andExpect(status().isOk()); // 200, so Stripe stops retrying

        assertThat(handledEvents()).isEqualTo(1);
        assertThat(paidAt(reference)).isEqualTo(firstPaidAt);
        assertThat(stripe.refunds).isEmpty();
    }

    @Test
    void aRepeatedLateEventIsRefundedOnlyOnce() throws Exception {
        String reference = holdTwoSeats("SF101");
        cancel(reference).andExpect(status().isOk());
        String late = paymentSucceeded("evt_late_dup", "pi_late", reference, TOTAL_CENTS);

        sendStripeEvent(late).andExpect(status().isOk());
        sendStripeEvent(late).andExpect(status().isOk());

        assertThat(stripe.refunds).hasSize(1); // the repeat is recognised and skipped
    }

    @Test
    void anEventWithAWrongSignatureIsRejected() throws Exception {
        String reference = holdTwoSeats("SF101");
        String forged = paymentSucceeded("evt_forged", "pi_test_" + reference, reference, TOTAL_CENTS);

        // Someone who knows our URL but not the secret tries to mark a booking as paid
        mockMvc.perform(post("/api/stripe/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "t=" + Instant.now().getEpochSecond() + ",v1=" + "ab".repeat(32))
                        .content(forged))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/stripe/webhook").contentType(MediaType.APPLICATION_JSON).content(forged))
                .andExpect(status().isBadRequest());

        assertThat(statusOf(reference)).isEqualTo("HELD");
        assertThat(handledEvents()).isZero();
    }

    @Test
    void otherEventTypesAreAcknowledgedAndIgnored() throws Exception {
        String reference = holdTwoSeats("SF101");

        sendStripeEvent(paymentSucceeded("evt_other", "pi_test_" + reference, reference, TOTAL_CENTS)
                .replace("payment_intent.succeeded", "payment_intent.created"))
                .andExpect(status().isOk());

        assertThat(statusOf(reference)).isEqualTo("HELD");
    }

    // ---- Late or wrong payments ----

    @Test
    void aPaymentThatArrivesAfterTheHoldExpiredIsRefunded() throws Exception {
        String reference = holdTwoSeats("SF101");
        startPayment(reference, "Patel");
        moveDeadlineIntoThePast(reference);
        bookingService.expireOverdueHolds(100); // the job wins the race: seats are back on sale
        assertThat(seatsLeft("SF101")).isEqualTo(42);

        sendStripeEvent(paymentSucceeded("evt_late", "pi_test_" + reference, reference, TOTAL_CENTS))
                .andExpect(status().isOk());

        assertThat(statusOf(reference)).isEqualTo("EXPIRED");   // no seats were taken back
        assertThat(seatsLeft("SF101")).isEqualTo(42);
        assertThat(stripe.refunds).containsExactly("pi_test_" + reference + "|skyflow-refund-pi_test_" + reference);
        assertThat(refundedAt(reference)).isNotNull();
    }

    @Test
    void aPaymentJustAfterTheDeadlineStillCountsIfTheSeatsAreStillHeld() throws Exception {
        String reference = holdTwoSeats("SF101");
        startPayment(reference, "Patel");
        moveDeadlineIntoThePast(reference); // the job hasn't run yet, so the seats are still ours

        sendStripeEvent(paymentSucceeded("evt_just_in_time", "pi_test_" + reference, reference, TOTAL_CENTS))
                .andExpect(status().isOk());

        assertThat(statusOf(reference)).isEqualTo("CONFIRMED");
        assertThat(stripe.refunds).isEmpty();
        assertThat(bookingService.expireOverdueHolds(100)).isZero(); // and the job leaves it alone
    }

    @Test
    void aPaymentOfTheWrongAmountIsRefunded() throws Exception {
        String reference = holdTwoSeats("SF101");

        sendStripeEvent(paymentSucceeded("evt_cheap", "pi_other", reference, 100))
                .andExpect(status().isOk());

        assertThat(statusOf(reference)).isEqualTo("HELD");
        assertThat(stripe.refunds).containsExactly("pi_other|skyflow-refund-pi_other");
    }

    @Test
    void aPaymentForAnUnknownBookingIsRefunded() throws Exception {
        sendStripeEvent(paymentSucceeded("evt_unknown", "pi_ghost", "NOPE42", TOTAL_CENTS))
                .andExpect(status().isOk());

        assertThat(stripe.refunds).containsExactly("pi_ghost|skyflow-refund-pi_ghost");
    }

    // ---- Cancelling after paying ----

    @Test
    void aPaymentMadeOnAnotherSkyflowIsLeftAlone() throws Exception {
        // The laptop and the online site share one Stripe account, so each hears about the other's payments
        String event = paymentSucceeded("evt_other_site", "pi_other_site", "ZZZZZZ", 28900)
                .replace("\"booking_reference\"", "\"site\": \"online\", \"booking_reference\"");

        sendStripeEvent(event).andExpect(status().isOk());

        assertThat(stripe.refunds).isEmpty();
    }

    @Test
    void cancellingAPaidBookingRefundsItAndGivesTheSeatsBack() throws Exception {
        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");

        cancel(reference)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.refundedAt").isNotEmpty());

        assertThat(seatsLeft("SF101")).isEqualTo(42);
        assertThat(stripe.refunds).containsExactly("pi_test_" + reference + "|skyflow-refund-pi_test_" + reference);
    }
}
