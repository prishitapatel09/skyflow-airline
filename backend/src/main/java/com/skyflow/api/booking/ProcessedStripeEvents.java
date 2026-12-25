package com.skyflow.api.booking;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * Remembers which Stripe events we've already handled (table stripe_events).
 * Plain SQL on purpose: one INSERT is all we need, no entity required.
 */
@Repository
public class ProcessedStripeEvents {

    private final JdbcTemplate jdbc;

    public ProcessedStripeEvents(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @return true the first time an event id is seen, false for a repeat delivery.
     * ON CONFLICT DO NOTHING: two copies arriving at the same moment can't both
     * insert, because event_id is the primary key. The database decides.
     */
    public boolean firstTime(String eventId, String type, Instant now) {
        return jdbc.update("""
                INSERT INTO stripe_events (event_id, type, received_at) VALUES (?, ?, ?)
                ON CONFLICT (event_id) DO NOTHING
                """, eventId, type, Timestamp.from(now)) == 1;
    }
}
