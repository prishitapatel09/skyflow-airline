package com.skyflow.api.flight;

import com.jayway.jsonpath.JsonPath;
import com.skyflow.api.IntegrationTest;
import com.skyflow.api.booking.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Flight search through the Redis cache: hits, misses, and deleting stale copies. */
class FlightSearchCacheApiTest extends IntegrationTest {

    private static final String BOS_LAX_JAN_10 = "skyflow:v1:flight-search:BOS:LAX:2027-01-10";

    @Autowired
    private BookingService bookingService;

    private String searchBosLax() throws Exception {
        return mockMvc.perform(get("/api/flights").param("from", "BOS").param("to", "LAX").param("date", "2027-01-10"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** SF101's seat count as the search shows it. */
    private int sf101SeatsInSearch() throws Exception {
        List<Integer> seats = JsonPath.read(searchBosLax(), "$[?(@.flightNumber == 'SF101')].availableSeats");
        return seats.getFirst();
    }

    @Test
    void theFirstSearchSavesACopyWithA60SecondTimer() throws Exception {
        assertThat(redis.hasKey(BOS_LAX_JAN_10)).isFalse();

        searchBosLax();

        assertThat(redis.hasKey(BOS_LAX_JAN_10)).isTrue();
        assertThat(redis.getExpire(BOS_LAX_JAN_10)).isBetween(55L, 60L);
    }

    @Test
    void theNextSearchIsAnsweredFromRedisWithoutAskingPostgres() throws Exception {
        String fromPostgres = searchBosLax();
        // Change the seat count behind the cache's back, straight in the database
        // (the reset script puts it back before the next test)
        jdbc.update("UPDATE flights SET available_seats = 7 WHERE flight_number = 'SF101'");

        String fromRedis = searchBosLax();

        assertThat(fromRedis).isEqualTo(fromPostgres); // still 42, not 7: Postgres wasn't asked
    }

    @Test
    void theCopyKeepsLocalTimes() throws Exception {
        searchBosLax();
        String fromRedis = searchBosLax();

        // 8:00 AM Boston time, not converted to "13:00Z" on the way through Redis
        assertThat(fromRedis).contains("\"departureTime\":\"2027-01-10T08:00:00-05:00\"");
    }

    @Test
    void bookingASeatDeletesTheCopySoTheNextSearchSeesTheNewCount() throws Exception {
        assertThat(sf101SeatsInSearch()).isEqualTo(42);

        holdTwoSeats("SF101");

        assertThat(redis.hasKey(BOS_LAX_JAN_10)).isFalse();
        assertThat(sf101SeatsInSearch()).isEqualTo(40);
    }

    @Test
    void cancellingDeletesTheCopyToo() throws Exception {
        String reference = holdTwoSeats("SF101");
        assertThat(sf101SeatsInSearch()).isEqualTo(40);

        mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lastName\": \"Patel\"}"))
                .andExpect(status().isOk());

        assertThat(sf101SeatsInSearch()).isEqualTo(42);
    }

    @Test
    void anExpiredHoldDeletesTheCopyToo() throws Exception {
        String reference = holdTwoSeats("SF101");
        assertThat(sf101SeatsInSearch()).isEqualTo(40);
        moveDeadlineIntoThePast(reference);

        bookingService.expireOverdueHolds(100);

        assertThat(sf101SeatsInSearch()).isEqualTo(42);
    }

    @Test
    void otherRoutesKeepTheirCopies() throws Exception {
        searchBosLax();
        mockMvc.perform(get("/api/flights").param("from", "JFK").param("to", "ORD").param("date", "2027-01-11"))
                .andExpect(status().isOk());

        holdTwoSeats("SF101"); // BOS -> LAX only

        assertThat(redis.hasKey("skyflow:v1:flight-search:JFK:ORD:2027-01-11")).isTrue();
    }

    @Test
    void errorsAreNotCached() throws Exception {
        mockMvc.perform(get("/api/flights").param("from", "XYZ").param("to", "LAX").param("date", "2027-01-10"))
                .andExpect(status().isNotFound());

        assertThat(redis.keys("skyflow:v1:flight-search:*")).isEmpty();
    }

    @Test
    void theAirportListIsKeptForAnHour() throws Exception {
        mockMvc.perform(get("/api/airports")).andExpect(status().isOk());

        assertThat(redis.getExpire("skyflow:v1:airports")).isBetween(3590L, 3600L);
    }
}
