package com.skyflow.api.booking;

import com.skyflow.api.common.ConflictException;
import com.skyflow.api.common.NotFoundException;
import com.skyflow.api.flight.Flight;
import com.skyflow.api.flight.FlightRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Business rules for creating, viewing and cancelling bookings.
 */
@Service
public class BookingService {

    // No 0/O or 1/I, so references are easy to read out loud
    private static final String REFERENCE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int REFERENCE_LENGTH = 6;

    private final BookingRepository bookings;
    private final FlightRepository flights;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public BookingService(BookingRepository bookings, FlightRepository flights, Clock clock) {
        this.bookings = bookings;
        this.flights = flights;
        this.clock = clock;
    }

    /**
     * @Transactional = all or nothing. If anything below throws, every change
     * (including the seats taken) is rolled back.
     */
    /** A guest booking (nobody logged in). */
    @Transactional
    public BookingResponse create(CreateBookingRequest request) {
        return create(request, null);
    }

    /**
     * @param userId the logged-in account to save it under, or null for a guest
     */
    @Transactional
    public BookingResponse create(CreateBookingRequest request, Long userId) {
        Flight flight = flights.findWithAirportsById(request.flightId())
                .orElseThrow(() -> new NotFoundException("Flight " + request.flightId() + " not found"));

        Instant now = clock.instant();
        if (!flight.getDepartureTime().isAfter(now)) {
            throw new ConflictException("Flight " + flight.getFlightNumber() + " has already departed");
        }

        int seats = request.passengers().size();
        if (flights.reserveSeats(flight.getId(), seats) == 0) {
            throw new ConflictException("Not enough seats left on flight " + flight.getFlightNumber()
                    + " for " + seats + " passenger(s)");
        }

        List<Passenger> passengers = request.passengers().stream()
                .map(p -> new Passenger(p.firstName().trim(), p.lastName().trim(), p.dateOfBirth()))
                .toList();
        BigDecimal totalPrice = flight.getPrice().multiply(BigDecimal.valueOf(seats));

        Booking booking = new Booking(newReference(), flight,
                request.contactEmail().trim().toLowerCase(Locale.ROOT), passengers, totalPrice, now);
        booking.belongTo(userId);

        return BookingResponse.from(bookings.save(booking));
    }

    @Transactional(readOnly = true)
    public BookingResponse find(String reference, String lastName) {
        return BookingResponse.from(findOwnedBooking(reference, lastName));
    }

    @Transactional
    public BookingResponse cancel(String reference, String lastName) {
        return cancel(findOwnedBooking(reference, lastName));
    }

    /** "My bookings": every booking made while logged in to this account. */
    @Transactional(readOnly = true)
    public List<BookingResponse> findAllForUser(long userId) {
        return bookings.findAllByUserIdWithDetails(userId).stream().map(BookingResponse::from).toList();
    }

    /**
     * Cancel from "My bookings": no last name needed, the login proves who you are.
     * Someone else's booking gets the same 404 as one that doesn't exist,
     * so you can't even tell that it's there.
     */
    @Transactional
    public BookingResponse cancelForUser(String reference, long userId) {
        String ref = reference.trim().toUpperCase(Locale.ROOT);
        Booking booking = bookings.findByReferenceWithDetails(ref)
                .filter(b -> Long.valueOf(userId).equals(b.getUserId()))
                .orElseThrow(() -> new NotFoundException("No booking " + ref + " in your account"));
        return cancel(booking);
    }

    private BookingResponse cancel(Booking booking) {
        if (booking.isCancelled()) {
            throw new ConflictException("Booking " + booking.getReference() + " is already cancelled");
        }
        Instant now = clock.instant();
        if (!booking.getFlight().getDepartureTime().isAfter(now)) {
            throw new ConflictException("Booking " + booking.getReference()
                    + " can't be cancelled: the flight has already departed");
        }

        booking.cancel(now);
        flights.releaseSeats(booking.getFlight().getId(), booking.getPassengerCount());
        return BookingResponse.from(booking);
    }

    /**
     * Reference + last name of any passenger, like "Manage booking" on airline sites.
     * Wrong last name gives the same 404 as a wrong reference, so nobody can
     * find out which references exist by guessing.
     */
    private Booking findOwnedBooking(String reference, String lastName) {
        String ref = reference.trim().toUpperCase(Locale.ROOT);
        return bookings.findByReferenceWithDetails(ref)
                .filter(b -> b.hasPassengerWithLastName(lastName))
                .orElseThrow(() -> new NotFoundException(
                        "No booking found with reference " + ref + " and that last name"));
    }

    private String newReference() {
        String reference;
        do {
            StringBuilder sb = new StringBuilder(REFERENCE_LENGTH);
            for (int i = 0; i < REFERENCE_LENGTH; i++) {
                sb.append(REFERENCE_CHARS.charAt(random.nextInt(REFERENCE_CHARS.length())));
            }
            reference = sb.toString();
        } while (bookings.existsByReference(reference)); // 1 in ~1 billion chance of a repeat
        return reference;
    }
}
