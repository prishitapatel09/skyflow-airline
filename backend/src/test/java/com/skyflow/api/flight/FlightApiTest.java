package com.skyflow.api.flight;

import com.skyflow.api.IntegrationTest;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for health, airports and flight search:
 * real HTTP requests (via MockMvc) through the real app to the test database.
 */
class FlightApiTest extends IntegrationTest {

    @Test
    void healthIsUp() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void listsAllAirportsSortedByCity() throws Exception {
        mockMvc.perform(get("/api/airports"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].code").value("BOS"))
                .andExpect(jsonPath("$[0].city").value("Boston"))
                .andExpect(jsonPath("$[0].timeZone").value("America/New_York"))
                .andExpect(jsonPath("$[5].city").value("Seattle"));
    }

    @Test
    void searchFindsFlightsWithLocalTimes() throws Exception {
        mockMvc.perform(get("/api/flights").param("from", "BOS").param("to", "LAX").param("date", "2027-01-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].flightNumber").value("SF101"))
                .andExpect(jsonPath("$[0].origin.code").value("BOS"))
                .andExpect(jsonPath("$[0].destination.city").value("Los Angeles"))
                .andExpect(jsonPath("$[0].departureTime").value("2027-01-10T08:00:00-05:00")) // Boston time
                .andExpect(jsonPath("$[0].arrivalTime").value("2027-01-10T11:35:00-08:00"))   // LA time
                .andExpect(jsonPath("$[0].durationMinutes").value(395))
                .andExpect(jsonPath("$[0].price").value(289.00))
                .andExpect(jsonPath("$[0].availableSeats").value(42))
                .andExpect(jsonPath("$[1].flightNumber").value("SF103")); // later flight comes second
    }

    @Test
    void searchAcceptsLowercaseCodesAndShowsSoldOutFlights() throws Exception {
        mockMvc.perform(get("/api/flights").param("from", "bos").param("to", "jfk").param("date", "2027-01-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].flightNumber").value("SF601"))
                .andExpect(jsonPath("$[0].availableSeats").value(0));
    }

    @Test
    void searchWithNoFlightsThatDayReturnsEmptyList() throws Exception {
        mockMvc.perform(get("/api/flights").param("from", "BOS").param("to", "LAX").param("date", "2027-02-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void unknownAirportIs404() throws Exception {
        mockMvc.perform(get("/api/flights").param("from", "XYZ").param("to", "LAX").param("date", "2027-01-10"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Unknown airport code: XYZ"));
    }

    @Test
    void missingDateIs400() throws Exception {
        mockMvc.perform(get("/api/flights").param("from", "BOS").param("to", "LAX"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("date")));
    }
}
