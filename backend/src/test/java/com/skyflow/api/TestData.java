package com.skyflow.api;

import com.skyflow.api.airport.Airport;
import com.skyflow.api.flight.Flight;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Ready-made sample objects for unit tests, so each test stays short.
 * Ids are normally given by the database; here we set them by hand.
 */
public final class TestData {

    private TestData() {
    }

    public static Airport bos() { return airport(1L, "BOS", "Boston", "America/New_York"); }
    public static Airport jfk() { return airport(2L, "JFK", "New York", "America/New_York"); }
    public static Airport lax() { return airport(4L, "LAX", "Los Angeles", "America/Los_Angeles"); }
    public static Airport sfo() { return airport(5L, "SFO", "San Francisco", "America/Los_Angeles"); }

    /** SF101: Boston 08:00 -> Los Angeles 11:35 on 2027-01-10, $289.00, 42 of 180 seats left. */
    public static Flight sf101() {
        return flight(6L, "SF101", bos(), lax(),
                Instant.parse("2027-01-10T13:00:00Z"), Instant.parse("2027-01-10T19:35:00Z"),
                "289.00", 180, 42);
    }

    public static Airport airport(Long id, String code, String city, String timeZone) {
        Airport airport = new Airport(code, city + " Airport", city, "United States", timeZone);
        ReflectionTestUtils.setField(airport, "id", id);
        return airport;
    }

    public static Flight flight(Long id, String number, Airport from, Airport to,
                                Instant departure, Instant arrival,
                                String price, int totalSeats, int availableSeats) {
        Flight flight = new Flight(number, from, to, departure, arrival,
                new BigDecimal(price), totalSeats, availableSeats);
        ReflectionTestUtils.setField(flight, "id", id);
        return flight;
    }
}
