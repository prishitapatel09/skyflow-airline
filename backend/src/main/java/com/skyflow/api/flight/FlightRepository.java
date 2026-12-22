package com.skyflow.api.flight;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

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
}
