package com.skyflow.api.flight;

import com.skyflow.api.airport.Airport;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * DTO: exactly what the API sends back for a flight.
 * Times are shown in each airport's local time (departure in origin time, arrival in destination time).
 */
public record FlightResponse(
        Long id,
        String flightNumber,
        AirportSummary origin,
        AirportSummary destination,
        OffsetDateTime departureTime,
        OffsetDateTime arrivalTime,
        long durationMinutes,
        BigDecimal price,
        int availableSeats) {

    public record AirportSummary(String code, String city) {
        public static AirportSummary from(Airport airport) {
            return new AirportSummary(airport.getCode(), airport.getCity());
        }
    }

    public static FlightResponse from(Flight flight) {
        Airport origin = flight.getOrigin();
        Airport destination = flight.getDestination();
        return new FlightResponse(
                flight.getId(),
                flight.getFlightNumber(),
                AirportSummary.from(origin),
                AirportSummary.from(destination),
                flight.getDepartureTime().atZone(origin.zoneId()).toOffsetDateTime(),
                flight.getArrivalTime().atZone(destination.zoneId()).toOffsetDateTime(),
                Duration.between(flight.getDepartureTime(), flight.getArrivalTime()).toMinutes(),
                flight.getPrice(),
                flight.getAvailableSeats());
    }
}
