package com.skyflow.api.booking;

import com.skyflow.api.common.ConflictException;
import com.skyflow.api.common.NotFoundException;
import com.skyflow.api.email.EmailKind;
import com.skyflow.api.email.EmailOutbox;
import com.skyflow.api.flight.Flight;
import com.skyflow.api.flight.FlightRepository;
import com.skyflow.api.flight.FlightSearchCache;
import com.skyflow.api.payment.PaymentGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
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
    private final Duration holdDuration;
    private final PaymentGateway payments;
    private final FlightSearchCache searchCache;
    private final EmailOutbox emails;
    private final BookingMetrics metrics;
    private final SecureRandom random = new SecureRandom();

    public BookingService(BookingRepository bookings, FlightRepository flights, Clock clock,
                          @Value("${skyflow.booking.hold-duration:10m}") Duration holdDuration,
                          PaymentGateway payments, FlightSearchCache searchCache,
                          EmailOutbox emails, BookingMetrics metrics) {
        this.bookings = bookings;
        this.flights = flights;
        this.clock = clock;
        this.holdDuration = holdDuration;
        this.payments = payments;
        this.searchCache = searchCache;
        this.emails = emails;
        this.metrics = metrics;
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
        searchCache.forget(flight); // seat count changed: the cached search for this route is out of date

        List<Passenger> passengers = request.passengers().stream()
                .map(p -> new Passenger(p.firstName().trim(), p.lastName().trim(), p.dateOfBirth()))
                .toList();
        BigDecimal totalPrice = flight.getPrice().multiply(BigDecimal.valueOf(seats));

        // The seats are already taken (reserveSeats above), so nobody else can book them.
        // The booking is HELD until it's paid, or until the deadline passes.
        Booking booking = new Booking(newReference(), flight,
                request.contactEmail().trim().toLowerCase(Locale.ROOT), passengers, totalPrice,
                now, now.plus(holdDuration));
        booking.belongTo(userId);

        Booking saved = bookings.save(booking);
        metrics.count(BookingMetrics.Event.HELD);
        return BookingResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public BookingResponse find(String reference, String lastName) {
        return BookingResponse.from(findOwnedBooking(reference, lastName, false));
    }

    @Transactional
    public BookingResponse cancel(String reference, String lastName) {
        return cancel(findOwnedBooking(reference, lastName, true));
    }

    /**
     * Run by HoldExpiryJob: expire up to `limit` overdue holds and give their seats back.
     * One short transaction per batch, so rows stay locked only briefly.
     *
     * @return how many bookings were expired
     */
    @Transactional
    public int expireOverdueHolds(int limit) {
        List<Booking> overdue = bookings.lockOverdueHolds(clock.instant(), limit);
        for (Booking booking : overdue) {
            booking.expire();
            metrics.count(BookingMetrics.Event.EXPIRED);
            flights.releaseSeats(booking.getFlight().getId(), booking.getPassengerCount());
            searchCache.forget(booking.getFlight());
        }
        return overdue.size();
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
        bookings.lockByReference(ref); // lock first (see findOwnedBooking)
        Booking booking = bookings.findByReferenceWithDetails(ref)
                .filter(b -> Long.valueOf(userId).equals(b.getUserId()))
                .orElseThrow(() -> new NotFoundException("No booking " + ref + " in your account"));
        return cancel(booking);
    }

    private BookingResponse cancel(Booking booking) {
        if (booking.isCancelled()) {
            throw new ConflictException("Booking " + booking.getReference() + " is already cancelled");
        }
        if (booking.isExpired()) {
            // The expiry job already gave the seats back: cancelling now would give them back twice
            throw new ConflictException("Booking " + booking.getReference()
                    + " expired because it wasn't paid in time, so there's nothing to cancel");
        }
        Instant now = clock.instant();
        if (!booking.getFlight().getDepartureTime().isAfter(now)) {
            throw new ConflictException("Booking " + booking.getReference()
                    + " can't be cancelled: the flight has already departed");
        }

        if (booking.isPaid()) {
            // Paid with Stripe: give the money back. The key makes a retried refund harmless.
            payments.refund(booking.getPaymentIntentId(), refundKey(booking.getPaymentIntentId()));
            booking.markRefunded(now);
            // Only paid bookings get a cancellation email (an unpaid hold just goes away)
            emails.add(booking.getId(), EmailKind.BOOKING_CANCELLED, now);
        }
        booking.cancel(now);
        metrics.count(BookingMetrics.Event.CANCELLED);
        flights.releaseSeats(booking.getFlight().getId(), booking.getPassengerCount());
        searchCache.forget(booking.getFlight());
        return BookingResponse.from(booking);
    }

    /**
     * Reference + last name of any passenger, like "Manage booking" on airline sites.
     * Wrong last name gives the same 404 as a wrong reference, so nobody can
     * find out which references exist by guessing.
     */
    /** Same key for every refund of one payment, so Stripe refunds it at most once. */
    static String refundKey(String paymentIntentId) {
        return "skyflow-refund-" + paymentIntentId;
    }

    Booking findOwnedBooking(String reference, String lastName, boolean forChange) {
        String ref = reference.trim().toUpperCase(Locale.ROOT);
        if (forChange) {
            // Lock the row BEFORE reading it. If someone else holds the lock, we wait here,
            // and once they're done we read their result, not an old copy.
            // (It must be the first read: Hibernate reuses an entity it has already loaded.)
            bookings.lockByReference(ref);
        }
        return bookings.findByReferenceWithDetails(ref)
                .filter(b -> b.hasPassengerWithLastName(lastName))
                .orElseThrow(() -> new NotFoundException(
                        "No booking found with reference " + ref + " and that last name"));
    }

    static String holdExpiredMessage(Booking booking) {
        return "Your hold on booking " + booking.getReference()
                + " expired before payment, so the seats were released. Please book again.";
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
