package com.skyflow.api.booking;

import com.skyflow.api.flight.Flight;
import com.skyflow.api.flight.FlightResponse.AirportSummary;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * DTO: what the API sends back for a booking.
 * Anyone with the reference + a last name can see this, so it leaves out
 * private details: no dates of birth, and the email is partly hidden.
 */
public record BookingResponse(
        String reference,
        BookingStatus status,
        FlightSummary flight,
        List<PassengerSummary> passengers,
        int passengerCount,
        BigDecimal totalPrice,
        String contactEmail,
        Instant createdAt,
        Instant cancelledAt,
        Instant holdExpiresAt, // only while HELD: the payment deadline
        Instant paidAt,
        Instant refundedAt) {

    public record FlightSummary(
            String flightNumber,
            AirportSummary origin,
            AirportSummary destination,
            OffsetDateTime departureTime,
            OffsetDateTime arrivalTime) {

        static FlightSummary from(Flight flight) {
            return new FlightSummary(
                    flight.getFlightNumber(),
                    AirportSummary.from(flight.getOrigin()),
                    AirportSummary.from(flight.getDestination()),
                    flight.getDepartureTime().atZone(flight.getOrigin().zoneId()).toOffsetDateTime(),
                    flight.getArrivalTime().atZone(flight.getDestination().zoneId()).toOffsetDateTime());
        }
    }

    public record PassengerSummary(String firstName, String lastName) {
    }

    public static BookingResponse from(Booking booking) {
        return new BookingResponse(
                booking.getReference(),
                booking.getStatus(),
                FlightSummary.from(booking.getFlight()),
                booking.getPassengers().stream()
                        .map(p -> new PassengerSummary(p.getFirstName(), p.getLastName()))
                        .toList(),
                booking.getPassengerCount(),
                booking.getTotalPrice(),
                maskEmail(booking.getContactEmail()),
                booking.getCreatedAt(),
                booking.getCancelledAt(),
                booking.getStatus() == BookingStatus.HELD ? booking.getHoldExpiresAt() : null,
                booking.getPaidAt(),
                booking.getRefundedAt());
    }

    // "prishita@example.com" -> "p***@example.com"
    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        return at <= 1 ? "***" + email.substring(Math.max(at, 0)) : email.charAt(0) + "***" + email.substring(at);
    }
}
