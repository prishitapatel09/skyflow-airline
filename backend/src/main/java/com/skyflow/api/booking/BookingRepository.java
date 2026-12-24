package com.skyflow.api.booking;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    boolean existsByReference(String reference);

    /**
     * PESSIMISTIC LOCK: SELECT ... FOR UPDATE.
     * Locks this booking's row until our transaction ends. Anyone else who tries to
     * lock it (confirm, cancel, the expiry job) WAITS here until we're done, then
     * reads the new state. So two changes to one booking can never overlap.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.reference = :reference")
    Optional<Booking> lockByReference(String reference);

    /**
     * For the expiry job: HELD bookings past their deadline, locked.
     * SKIP LOCKED = if a booking is locked right now (someone is paying for it this
     * very moment), skip it instead of waiting. The next run will look again.
     * It also lets several servers run the job at once without fighting over rows.
     */
    @Query(value = """
            SELECT * FROM bookings
            WHERE status = 'HELD' AND hold_expires_at <= :now
            ORDER BY hold_expires_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<Booking> lockOverdueHolds(Instant now, int limit);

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
