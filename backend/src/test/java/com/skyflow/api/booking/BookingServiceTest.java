package com.skyflow.api.booking;

import com.skyflow.api.TestData;
import com.skyflow.api.common.ConflictException;
import com.skyflow.api.common.NotFoundException;
import com.skyflow.api.flight.Flight;
import com.skyflow.api.flight.FlightRepository;
import com.skyflow.api.email.EmailOutbox;
import com.skyflow.api.flight.FlightSearchCache;
import com.skyflow.api.payment.PaymentGateway;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the booking rules.
 * The repositories are Mockito fakes and the clock is frozen,
 * so only BookingService's own logic is being tested. No Spring, no database.
 */
@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    // "Now" in most tests: before every sample flight departs
    private static final Instant BEFORE_DEPARTURE = Instant.parse("2026-12-22T12:00:00Z");
    // "Now" in departed-flight tests: after SF101 has left
    private static final Instant AFTER_DEPARTURE = Instant.parse("2027-02-01T00:00:00Z");

    @Mock
    private BookingRepository bookings;

    @Mock
    private FlightRepository flights;

    @Mock
    private PaymentGateway payments;

    @Mock
    private FlightSearchCache searchCache;

    @Mock
    private EmailOutbox emails;

    private BookingService service;
    private final Flight sf101 = TestData.sf101();

    @BeforeEach
    void setUp() {
        service = serviceAt(BEFORE_DEPARTURE);
    }

    private BookingService serviceAt(Instant now) {
        // Constructor injection pays off: no Spring needed, just pass in the fakes
        return new BookingService(bookings, flights, Clock.fixed(now, ZoneOffset.UTC), Duration.ofMinutes(10),
                payments, searchCache, emails,
                new BookingMetrics(new SimpleMeterRegistry()));
    }

    private static CreateBookingRequest twoPassengerRequest(Long flightId, String email) {
        return new CreateBookingRequest(flightId, email, List.of(
                new PassengerRequest("Prishita", "Patel", LocalDate.of(2002, 5, 14)),
                new PassengerRequest("Asha", "Patel", LocalDate.of(1975, 9, 2))));
    }

    private Booking existingBooking() {
        return new Booking("ABC234", sf101, "p@example.com",
                List.of(new Passenger("Prishita", "Patel", LocalDate.of(2002, 5, 14)),
                        new Passenger("Asha", "Patel", LocalDate.of(1975, 9, 2))),
                new BigDecimal("578.00"), BEFORE_DEPARTURE.minusSeconds(86_400), BEFORE_DEPARTURE.plusSeconds(600));
    }

    // ---------- create ----------

    @Test
    void createsBookingWithCorrectPriceEmailAndReference() {
        // Arrange: the flight exists, seats can be reserved, references are free
        when(flights.findWithAirportsById(6L)).thenReturn(Optional.of(sf101));
        when(flights.reserveSeats(6L, 2)).thenReturn(1);
        when(bookings.existsByReference(anyString())).thenReturn(false);
        when(bookings.save(any(Booking.class))).thenAnswer(call -> call.getArgument(0));

        // Act
        BookingResponse response = service.create(twoPassengerRequest(6L, "  Prishita@Example.COM "));

        // Assert: the response
        assertThat(response.status()).isEqualTo(BookingStatus.HELD);
        assertThat(response.holdExpiresAt()).isEqualTo(BEFORE_DEPARTURE.plus(Duration.ofMinutes(10)));
        assertThat(response.totalPrice()).isEqualByComparingTo("578.00"); // 2 x 289.00
        assertThat(response.passengerCount()).isEqualTo(2);
        assertThat(response.reference()).matches("[A-HJ-NP-Z2-9]{6}"); // 6 chars, no 0/O/1/I
        assertThat(response.contactEmail()).isEqualTo("p***@example.com");

        // Assert: what was actually saved
        ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
        verify(bookings).save(saved.capture());
        assertThat(saved.getValue().getContactEmail()).isEqualTo("prishita@example.com");
        verify(flights).reserveSeats(6L, 2);
    }

    @Test
    void rejectsBookingForUnknownFlight() {
        when(flights.findWithAirportsById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(twoPassengerRequest(99L, "a@b.com")))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Flight 99 not found");

        verify(flights, never()).reserveSeats(anyLong(), anyInt());
        verifyNoInteractions(bookings);
    }

    @Test
    void rejectsBookingWhenFlightHasDeparted() {
        service = serviceAt(AFTER_DEPARTURE);
        when(flights.findWithAirportsById(6L)).thenReturn(Optional.of(sf101));

        assertThatThrownBy(() -> service.create(twoPassengerRequest(6L, "a@b.com")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already departed");

        verify(flights, never()).reserveSeats(anyLong(), anyInt());
        verifyNoInteractions(bookings);
    }

    @Test
    void rejectsBookingWhenNotEnoughSeatsAndSavesNothing() {
        when(flights.findWithAirportsById(6L)).thenReturn(Optional.of(sf101));
        when(flights.reserveSeats(6L, 2)).thenReturn(0); // pretend the flight is full

        assertThatThrownBy(() -> service.create(twoPassengerRequest(6L, "a@b.com")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Not enough seats");

        verify(bookings, never()).save(any());
    }

    // ---------- find / cancel ----------

    @Test
    void findWithWrongLastNameIsNotFound() {
        when(bookings.findByReferenceWithDetails("ABC234")).thenReturn(Optional.of(existingBooking()));

        // lowercase reference on purpose: it should be normalized to ABC234
        assertThatThrownBy(() -> service.find("abc234", "Smith"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void cancelGivesSeatsBack() {
        when(bookings.findByReferenceWithDetails("ABC234")).thenReturn(Optional.of(existingBooking()));

        BookingResponse response = service.cancel("ABC234", "patel");

        assertThat(response.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(response.cancelledAt()).isEqualTo(BEFORE_DEPARTURE);
        verify(flights).releaseSeats(6L, 2);
    }

    @Test
    void cannotCancelTwice() {
        Booking alreadyCancelled = existingBooking();
        alreadyCancelled.cancel(BEFORE_DEPARTURE.minusSeconds(60));
        when(bookings.findByReferenceWithDetails("ABC234")).thenReturn(Optional.of(alreadyCancelled));

        assertThatThrownBy(() -> service.cancel("ABC234", "Patel"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already cancelled");

        verify(flights, never()).releaseSeats(anyLong(), anyInt());
    }

    @Test
    void cannotCancelAfterFlightHasDeparted() {
        service = serviceAt(AFTER_DEPARTURE);
        when(bookings.findByReferenceWithDetails("ABC234")).thenReturn(Optional.of(existingBooking()));

        assertThatThrownBy(() -> service.cancel("ABC234", "Patel"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already departed");

        verify(flights, never()).releaseSeats(anyLong(), anyInt());
    }
}
