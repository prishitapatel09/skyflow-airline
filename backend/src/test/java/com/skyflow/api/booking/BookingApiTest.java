package com.skyflow.api.booking;

import com.jayway.jsonpath.JsonPath;
import com.skyflow.api.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for booking, viewing and cancelling,
 * through the real app and the real (temporary) database.
 */
class BookingApiTest extends IntegrationTest {

    private String twoPatelsOn(String flightNumber) {
        return """
                {
                  "flightId": %d,
                  "contactEmail": "Prishita@Example.com",
                  "passengers": [
                    { "firstName": "Prishita", "lastName": "Patel", "dateOfBirth": "2002-05-14" },
                    { "firstName": "Asha",     "lastName": "Patel", "dateOfBirth": "1975-09-02" }
                  ]
                }
                """.formatted(flightId(flightNumber));
    }

    /** Books 2 Patels on a flight and returns the booking reference. */
    private String book(String flightNumber) throws Exception {
        String body = mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(twoPatelsOn(flightNumber)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.reference");
    }

    private org.springframework.test.web.servlet.ResultActions cancel(String reference, String lastName)
            throws Exception {
        return mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lastName\": \"" + lastName + "\"}"));
    }

    @Test
    void createsBookingAndTakesSeats() throws Exception {
        assertThat(seatsLeft("SF101")).isEqualTo(42);

        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(twoPatelsOn("SF101")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", matchesPattern("/api/bookings/[A-HJ-NP-Z2-9]{6}")))
                .andExpect(jsonPath("$.status").value("HELD"))                       // waiting for payment
                .andExpect(jsonPath("$.holdExpiresAt").value("2026-12-22T12:10:00Z")) // 10 minutes
                .andExpect(jsonPath("$.flight.flightNumber").value("SF101"))
                .andExpect(jsonPath("$.passengerCount").value(2))
                .andExpect(jsonPath("$.totalPrice").value(578.00))
                .andExpect(jsonPath("$.contactEmail").value("p***@example.com"))      // hidden
                .andExpect(jsonPath("$.passengers[0].lastName").value("Patel"))
                .andExpect(jsonPath("$.passengers[0].dateOfBirth").doesNotExist())   // never sent back
                .andExpect(jsonPath("$.createdAt").value("2026-12-22T12:00:00Z"));   // the fixed clock

        assertThat(seatsLeft("SF101")).isEqualTo(40);
        assertThat(bookingCount()).isEqualTo(1);
    }

    @Test
    void viewsBookingWithLowercaseLastName() throws Exception {
        String reference = book("SF101");

        mockMvc.perform(get("/api/bookings/{ref}", reference.toLowerCase()).param("lastName", "patel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value(reference))
                .andExpect(jsonPath("$.passengers.length()").value(2));
    }

    @Test
    void wrongLastNameIs404() throws Exception {
        String reference = book("SF101");

        mockMvc.perform(get("/api/bookings/{ref}", reference).param("lastName", "Smith"))
                .andExpect(status().isNotFound());
    }

    @Test
    void cancelGivesSeatsBack() throws Exception {
        String reference = book("SF101");
        assertThat(seatsLeft("SF101")).isEqualTo(40);

        cancel(reference, "Patel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledAt").value("2026-12-22T12:00:00Z"));

        assertThat(seatsLeft("SF101")).isEqualTo(42);
    }

    @Test
    void cancelTwiceIs409() throws Exception {
        String reference = book("SF101");
        cancel(reference, "Patel").andExpect(status().isOk());

        cancel(reference, "Patel")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Booking " + reference + " is already cancelled"));

        assertThat(seatsLeft("SF101")).isEqualTo(42); // seats not given back twice
    }

    @Test
    void soldOutFlightIs409AndSavesNothing() throws Exception {
        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(twoPatelsOn("SF601")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Not enough seats left on flight SF601 for 2 passenger(s)"));

        assertThat(bookingCount()).isZero();
        assertThat(seatsLeft("SF601")).isZero();
    }

    @Test
    void unknownFlightIs404() throws Exception {
        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"flightId": 99999, "contactEmail": "a@b.com",
                                 "passengers": [{"firstName": "A", "lastName": "B", "dateOfBirth": "2000-01-01"}]}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flight 99999 not found"));
    }

    @Test
    void invalidFieldsAre400AndListEachProblem() throws Exception {
        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"flightId": %d, "contactEmail": "not-an-email",
                                 "passengers": [{"firstName": "A", "lastName": "", "dateOfBirth": "2030-01-01"}]}
                                """.formatted(flightId("SF101"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Some fields are invalid"))
                .andExpect(jsonPath("$.errors.contactEmail").exists())
                .andExpect(jsonPath("$.errors['passengers[0].lastName']").exists())
                .andExpect(jsonPath("$.errors['passengers[0].dateOfBirth']").exists());

        assertThat(bookingCount()).isZero();
    }

    @Test
    void brokenJsonIs400() throws Exception {
        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"flightId\": 6, "))
                .andExpect(status().isBadRequest());
    }
}
