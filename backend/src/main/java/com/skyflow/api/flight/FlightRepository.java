package com.skyflow.api.flight;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Database access for flights.
 */
public interface FlightRepository extends JpaRepository<Flight, Long> {

    /**
     * Flights between two airports that depart in [start, end).
     * Written in JPQL (queries on Java classes, not tables); Hibernate turns it into SQL.
     * JOIN FETCH loads the airports in the same query instead of one extra query per flight.
     */
    @Query("""
            SELECT f FROM Flight f
            JOIN FETCH f.origin o
            JOIN FETCH f.destination d
            WHERE o.code = :from
              AND d.code = :to
              AND f.departureTime >= :start
              AND f.departureTime < :end
            ORDER BY f.departureTime
            """)
    List<Flight> search(String from, String to, Instant start, Instant end);

    @Query("""
            SELECT f FROM Flight f
            JOIN FETCH f.origin
            JOIN FETCH f.destination
            WHERE f.id = :id
            """)
    Optional<Flight> findWithAirportsById(Long id);

    /**
     * Takes seats ONLY if enough are left, as one indivisible database step.
     * Two people racing for the last seat: the database runs the updates one after the other,
     * so the second one finds too few seats and changes nothing.
     *
     * @return 1 if the seats were reserved, 0 if there weren't enough
     */
    @Modifying
    @Query("""
            UPDATE Flight f
            SET f.availableSeats = f.availableSeats - :seats
            WHERE f.id = :flightId AND f.availableSeats >= :seats
            """)
    int reserveSeats(Long flightId, int seats);

    /** Gives seats back when a booking is cancelled (never above total_seats). */
    @Modifying
    @Query("""
            UPDATE Flight f
            SET f.availableSeats = f.availableSeats + :seats
            WHERE f.id = :flightId AND f.availableSeats + :seats <= f.totalSeats
            """)
    int releaseSeats(Long flightId, int seats);
}
