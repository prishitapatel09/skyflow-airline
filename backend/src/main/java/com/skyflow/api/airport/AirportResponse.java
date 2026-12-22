package com.skyflow.api.airport;

/**
 * DTO: exactly what the API sends back for an airport (no internal database id).
 */
public record AirportResponse(String code, String name, String city, String country, String timeZone) {

    public static AirportResponse from(Airport airport) {
        return new AirportResponse(
                airport.getCode(),
                airport.getName(),
                airport.getCity(),
                airport.getCountry(),
                airport.getTimeZone());
    }
}
