package com.skyflow.api.booking;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    boolean existsByReference(String reference);

    // Loads the booking with its flight, airports and passengers in one query
    @Query("""
            SELECT DISTINCT b FROM Booking b
            JOIN FETCH b.flight f
            JOIN FETCH f.origin
            JOIN FETCH f.destination
            LEFT JOIN FETCH b.passengers
            WHERE b.reference = :reference
            """)
    Optional<Booking> findByReferenceWithDetails(String reference);

    // All bookings of one account, newest first, with everything the list shows (one query)
    @Query("""
            SELECT DISTINCT b FROM Booking b
            JOIN FETCH b.flight f
            JOIN FETCH f.origin
            JOIN FETCH f.destination
            LEFT JOIN FETCH b.passengers
            WHERE b.userId = :userId
            ORDER BY b.createdAt DESC, b.id DESC
            """)
    List<Booking> findAllByUserIdWithDetails(long userId);
}
