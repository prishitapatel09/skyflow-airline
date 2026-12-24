package com.skyflow.api.booking;

import com.jayway.jsonpath.JsonPath;
import com.skyflow.api.FixedClockConfiguration;
import com.skyflow.api.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Seat holds: HELD -> CONFIRMED (paid in time) or EXPIRED (not paid, seats back on sale).
 * The clock is frozen at 2026-12-22 12:00 UTC, so a new hold ends at 12:10.
 */
class SeatHoldApiTest extends IntegrationTest {

    @Autowired
    private BookingService bookingService;

    /** Holds 2 seats (the Patels) on a flight and returns the booking reference. */
    private String hold(String flightNumber) throws Exception {
        String body = mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "flightId": %d,
                                  "contactEmail": "prishita@example.com",
                                  "passengers": [
                                    { "firstName": "Prishita", "lastName": "Patel", "dateOfBirth": "2002-05-14" },
                                    { "firstName": "Asha",     "lastName": "Patel", "dateOfBirth": "1975-09-02" }
                                  ]
                                }
                                """.formatted(flightId(flightNumber))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.reference");
    }

    private ResultActions confirm(String reference, String lastName) throws Exception {
        return mockMvc.perform(post("/api/bookings/{ref}/confirm", reference)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lastName\": \"" + lastName + "\"}"));
    }

    private ResultActions cancel(String reference) throws Exception {
        return mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lastName\": \"Patel\"}"));
    }

    /** Pretend the 10 minutes are over, by moving the deadline into the past. */
    private void deadlinePassed(String reference) {
        jdbc.update("UPDATE bookings SET hold_expires_at = ? WHERE reference = ?",
                Timestamp.from(FixedClockConfiguration.NOW.minus(Duration.ofMinutes(1))), reference);
    }

    private String statusOf(String reference) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE reference = ?", String.class, reference);
    }

    @Test
    void aNewBookingHoldsItsSeatsForTenMinutes() throws Exception {
        String reference = hold("SF101");

        assertThat(statusOf(reference)).isEqualTo("HELD");
        assertThat(seatsLeft("SF101")).isEqualTo(40); // taken now, so nobody else can book them
    }

    @Test
    void payingInTimeConfirmsTheBooking() throws Exception {
        String reference = hold("SF101");

        confirm(reference.toLowerCase(), "patel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.holdExpiresAt").doesNotExist()); // no deadline any more

        assertThat(seatsLeft("SF101")).isEqualTo(40);
        assertThat(bookingService.expireOverdueHolds(100)).isZero(); // the job leaves it alone
    }

    @Test
    void payingTwiceGivesTheSameAnswer() throws Exception {
        String reference = hold("SF101");
        confirm(reference, "Patel").andExpect(status().isOk());

        // A double click or a retry must not fail, and must not change anything
        confirm(reference, "Patel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(seatsLeft("SF101")).isEqualTo(40);
    }

    @Test
    void confirmNeedsTheRightLastName() throws Exception {
        String reference = hold("SF101");

        confirm(reference, "Lovelace").andExpect(status().isNotFound());
        assertThat(statusOf(reference)).isEqualTo("HELD");
    }

    @Test
    void payingAfterTheDeadlineIsTooLateEvenBeforeTheJobRuns() throws Exception {
        String reference = hold("SF101");
        deadlinePassed(reference);

        confirm(reference, "Patel")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Your hold on booking " + reference
                        + " expired before payment, so the seats were released. Please book again."));
        assertThat(statusOf(reference)).isEqualTo("HELD"); // cleanup is the job's work
    }

    @Test
    void theJobExpiresOnlyOverdueHoldsAndGivesTheirSeatsBack() throws Exception {
        String overdue = hold("SF101");
        String fresh = hold("SF101");
        String paid = hold("SF101");
        confirm(paid, "Patel").andExpect(status().isOk());
        deadlinePassed(overdue);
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
        confirm(overdue, "Patel").andExpect(status().isConflict());
    }

    @Test
    void theJobWorksInBatches() throws Exception {
        String first = hold("SF101");
        String second = hold("SF101");
        deadlinePassed(first);
        deadlinePassed(second);

        assertThat(bookingService.expireOverdueHolds(1)).isEqualTo(1);
        assertThat(bookingService.expireOverdueHolds(1)).isEqualTo(1);
        assertThat(bookingService.expireOverdueHolds(1)).isZero();
        assertThat(seatsLeft("SF101")).isEqualTo(42);
    }

    @Test
    void cancellingAHeldBookingGivesTheSeatsBackOnce() throws Exception {
        String reference = hold("SF101");

        cancel(reference).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(seatsLeft("SF101")).isEqualTo(42);

        confirm(reference, "Patel").andExpect(status().isConflict()); // can't pay for a cancelled booking
    }

    @Test
    void anExpiredBookingCannotBeCancelled() throws Exception {
        String reference = hold("SF101");
        deadlinePassed(reference);
        bookingService.expireOverdueHolds(100);
        assertThat(seatsLeft("SF101")).isEqualTo(42);

        cancel(reference).andExpect(status().isConflict());
        assertThat(seatsLeft("SF101")).isEqualTo(42); // not 44: seats are only given back once
    }
}
