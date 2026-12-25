package com.skyflow.api.booking;

import com.skyflow.api.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Seat holds: HELD -> CONFIRMED (paid in time) or EXPIRED (not paid, seats back on sale).
 * The clock is frozen at 2026-12-22 12:00 UTC, so a new hold ends at 12:10.
 * (Payment details are tested in PaymentApiTest.)
 */
class SeatHoldApiTest extends IntegrationTest {

    @Autowired
    private BookingService bookingService;

    private ResultActions cancel(String reference) throws Exception {
        return mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lastName\": \"Patel\"}"));
    }

    @Test
    void aNewBookingHoldsItsSeatsForTenMinutes() throws Exception {
        String reference = holdTwoSeats("SF101");

        assertThat(statusOf(reference)).isEqualTo("HELD");
        assertThat(seatsLeft("SF101")).isEqualTo(40); // taken now, so nobody else can book them
    }

    @Test
    void payingInTimeConfirmsTheBooking() throws Exception {
        String reference = holdTwoSeats("SF101");

        payFor(reference, "Patel");

        assertThat(statusOf(reference)).isEqualTo("CONFIRMED");
        assertThat(seatsLeft("SF101")).isEqualTo(40);
        assertThat(bookingService.expireOverdueHolds(100)).isZero(); // the job leaves it alone
    }

    @Test
    void startingToPayAfterTheDeadlineIsTooLateEvenBeforeTheJobRuns() throws Exception {
        String reference = holdTwoSeats("SF101");
        moveDeadlineIntoThePast(reference);

        startPayment(reference, "Patel")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Your hold on booking " + reference
                        + " expired before payment, so the seats were released. Please book again."));
        assertThat(statusOf(reference)).isEqualTo("HELD"); // cleanup is the job's work
        assertThat(stripe.createKeys).isEmpty();            // Stripe was never asked
    }

    @Test
    void theJobExpiresOnlyOverdueHoldsAndGivesTheirSeatsBack() throws Exception {
        String overdue = holdTwoSeats("SF101");
        String fresh = holdTwoSeats("SF101");
        String paid = holdTwoSeats("SF101");
        payFor(paid, "Patel");
        moveDeadlineIntoThePast(overdue);
        assertThat(seatsLeft("SF101")).isEqualTo(36);

        assertThat(bookingService.expireOverdueHolds(100)).isEqualTo(1);

        assertThat(statusOf(overdue)).isEqualTo("EXPIRED");
        assertThat(statusOf(fresh)).isEqualTo("HELD");
        assertThat(statusOf(paid)).isEqualTo("CONFIRMED");
        assertThat(seatsLeft("SF101")).isEqualTo(38); // only the overdue hold's 2 seats came back

        // Running again changes nothing (no seats given back twice)
        assertThat(bookingService.expireOverdueHolds(100)).isZero();
        assertThat(seatsLeft("SF101")).isEqualTo(38);

        // And now it's too late to pay
        startPayment(overdue, "Patel").andExpect(status().isConflict());
    }

    @Test
    void theJobWorksInBatches() throws Exception {
        String first = holdTwoSeats("SF101");
        String second = holdTwoSeats("SF101");
        moveDeadlineIntoThePast(first);
        moveDeadlineIntoThePast(second);

        assertThat(bookingService.expireOverdueHolds(1)).isEqualTo(1);
        assertThat(bookingService.expireOverdueHolds(1)).isEqualTo(1);
        assertThat(bookingService.expireOverdueHolds(1)).isZero();
        assertThat(seatsLeft("SF101")).isEqualTo(42);
    }

    @Test
    void cancellingAHeldBookingGivesTheSeatsBackOnce() throws Exception {
        String reference = holdTwoSeats("SF101");

        cancel(reference).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(seatsLeft("SF101")).isEqualTo(42);
        assertThat(stripe.refunds).isEmpty(); // nothing was paid, so nothing to refund

        startPayment(reference, "Patel").andExpect(status().isConflict()); // can't pay for a cancelled booking
    }

    @Test
    void anExpiredBookingCannotBeCancelled() throws Exception {
        String reference = holdTwoSeats("SF101");
        moveDeadlineIntoThePast(reference);
        bookingService.expireOverdueHolds(100);
        assertThat(seatsLeft("SF101")).isEqualTo(42);

        cancel(reference).andExpect(status().isConflict());
        assertThat(seatsLeft("SF101")).isEqualTo(42); // not 44: seats are only given back once
    }
}
