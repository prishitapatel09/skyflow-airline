package com.skyflow.api.flight;

import com.skyflow.api.TestData;
import com.skyflow.api.airport.AirportRepository;
import com.skyflow.api.common.BadRequestException;
import com.skyflow.api.common.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the flight search rules.
 */
@ExtendWith(MockitoExtension.class)
class FlightServiceTest {

    private static final LocalDate JAN_15 = LocalDate.of(2027, 1, 15);

    @Mock
    private FlightRepository flights;

    @Mock
    private AirportRepository airports;

    @Mock
    private FlightSearchCache cache;

    private FlightService service;

    @BeforeEach
    void setUp() {
        service = new FlightService(flights, airports, cache);
        // Behave like an empty cache: always a miss, so the real search runs
        lenient().when(cache.getOrSearch(any(), any(), any(), any()))
                .thenAnswer(call -> call.<Supplier<List<FlightResponse>>>getArgument(3).get());
    }

    @Test
    void looksUpTheCacheWithCleanedUpCodes() {
        when(airports.findByCode("SFO")).thenReturn(Optional.of(TestData.sfo()));
        when(airports.findByCode("JFK")).thenReturn(Optional.of(TestData.jfk()));

        service.search(" sfo", "Jfk ", JAN_15);

        // "sfo" and "SFO" must share one cache entry, not two
        verify(cache).getOrSearch(eq("SFO"), eq("JFK"), eq(JAN_15), any());
    }

    @Test
    void rejectsSameOriginAndDestination() {
        assertThatThrownBy(() -> service.search("BOS", "bos", JAN_15))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("must be different");

        verifyNoInteractions(airports, flights, cache);
    }

    @Test
    void rejectsUnknownAirport() {
        when(airports.findByCode("XYZ")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.search("xyz", "LAX", JAN_15))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Unknown airport code: XYZ");

        verifyNoInteractions(flights);
    }

    @Test
    void searchesTheWholeLocalDayAtTheOriginAirport() {
        // Arrange
        when(airports.findByCode("SFO")).thenReturn(Optional.of(TestData.sfo()));
        when(airports.findByCode("JFK")).thenReturn(Optional.of(TestData.jfk()));
        when(flights.search(
                "SFO", "JFK",
                Instant.parse("2027-01-15T08:00:00Z"),
                Instant.parse("2027-01-16T08:00:00Z")))
                .thenReturn(List.of());

        // Act
        service.search("sfo", "jfk", JAN_15);

        // Assert: "Jan 15 in San Francisco" = midnight to midnight Pacific time
        // = 08:00 UTC on Jan 15 until 08:00 UTC on Jan 16
        verify(flights).search(
                "SFO", "JFK",
                Instant.parse("2027-01-15T08:00:00Z"),
                Instant.parse("2027-01-16T08:00:00Z"));
    }
}
