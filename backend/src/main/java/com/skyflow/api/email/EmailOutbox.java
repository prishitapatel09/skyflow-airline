package com.skyflow.api.email;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The email_outbox table (see V8__add_email_outbox.sql). add() and the relay's methods join the caller's transaction. */
@Component
public class EmailOutbox {

    record Pending(long id, EmailKind kind, String bookingReference) {
    }

    record Note(long id, EmailKind kind, String bookingReference, boolean alreadySent) {
    }

    private final JdbcTemplate jdbc;

    public EmailOutbox(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** "Send this email": saved in the SAME transaction as the booking change. Adding it twice is harmless. */
    public void add(long bookingId, EmailKind kind, Instant now) {
        jdbc.update("""
                INSERT INTO email_outbox (booking_id, kind, created_at) VALUES (?, ?, ?)
                ON CONFLICT (booking_id, kind) DO NOTHING
                """, bookingId, kind.name(), Timestamp.from(now));
    }

    /** Notes not yet given to RabbitMQ, locked (SKIP LOCKED: two relays never take the same note). */
    List<Pending> lockUnpublished(int limit) {
        return jdbc.query("""
                        SELECT o.id, o.kind, b.reference
                        FROM email_outbox o JOIN bookings b ON b.id = o.booking_id
                        WHERE o.published_at IS NULL
                        ORDER BY o.id
                        LIMIT ?
                        FOR UPDATE OF o SKIP LOCKED
                        """,
                (row, n) -> new Pending(row.getLong("id"), EmailKind.valueOf(row.getString("kind")),
                        row.getString("reference")),
                limit);
    }

    /** How many notes RabbitMQ doesn't have yet. */
    int countUnpublished() {
        return jdbc.queryForObject("SELECT count(*) FROM email_outbox WHERE published_at IS NULL", Integer.class);
    }

    void markPublished(long id, Instant now) {
        jdbc.update("UPDATE email_outbox SET published_at = ? WHERE id = ?", Timestamp.from(now), id);
    }

    Optional<Note> find(long id) {
        return jdbc.query("""
                        SELECT o.id, o.kind, b.reference, o.sent_at IS NOT NULL AS sent
                        FROM email_outbox o JOIN bookings b ON b.id = o.booking_id
                        WHERE o.id = ?
                        """,
                (row, n) -> new Note(row.getLong("id"), EmailKind.valueOf(row.getString("kind")),
                        row.getString("reference"), row.getBoolean("sent")),
                id).stream().findFirst();
    }

    /** Keeps the first time if it's called twice. */
    void markSent(long id, Instant now) {
        jdbc.update("UPDATE email_outbox SET sent_at = ? WHERE id = ? AND sent_at IS NULL", Timestamp.from(now), id);
    }
}
