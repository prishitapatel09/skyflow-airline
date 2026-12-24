package com.skyflow.api.booking;

import com.skyflow.api.TestData;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the Booking class itself. No fakes needed: it's plain Java.
 */
class BookingTest {

    private static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

    private Booking patelFamilyBooking() {
        return new Booking("ABC234", TestData.sf101(), "p@example.com",
                List.of(new Passenger("Prishita", "Patel", LocalDate.of(2002, 5, 14)),
                        new Passenger("Asha", "Patel", LocalDate.of(1975, 9, 2))),
                new BigDecimal("578.00"), NOW, NOW.plusSeconds(600));
    }

    @Test
    void newBookingStartsHeldWithItsPassengerCount() {
        // Act
        Booking booking = patelFamilyBooking();

        // Assert
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.HELD);
        assertThat(booking.isHoldActive(NOW)).isTrue();
        assertThat(booking.isHoldActive(NOW.plusSeconds(600))).isFalse(); // the deadline itself is too late
        assertThat(booking.getPassengerCount()).isEqualTo(2);
        assertThat(booking.isCancelled()).isFalse();
        assertThat(booking.getCancelledAt()).isNull();
    }

    @Test
    void lastNameCheckIgnoresCaseAndSpaces() {
        Booking booking = patelFamilyBooking();

        assertThat(booking.hasPassengerWithLastName("Patel")).isTrue();
        assertThat(booking.hasPassengerWithLastName("  pAtEl ")).isTrue();
        assertThat(booking.hasPassengerWithLastName("Smith")).isFalse();
    }

    @Test
    void cancelSetsStatusAndCancelTime() {
        // Arrange
        Booking booking = patelFamilyBooking();
        Instant cancelTime = NOW.plusSeconds(3600);

        // Act
        booking.cancel(cancelTime);

        // Assert
        assertThat(booking.isCancelled()).isTrue();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getCancelledAt()).isEqualTo(cancelTime);
    }
}
