package com.skyflow.api.booking;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.EnumMap;
import java.util.Map;

/**
 * Counts what happens to bookings, for the dashboard (Phase 13). "0 errors" can still be bad
 * news if nobody manages to book any more, so we watch the bookings themselves too.
 *
 * Prometheus sees it as skyflow_bookings_total{event="confirmed"}.
 */
@Component
public class BookingMetrics {

    public enum Event { HELD, CONFIRMED, CANCELLED, EXPIRED }

    private final Map<Event, Counter> counters = new EnumMap<>(Event.class);

    public BookingMetrics(MeterRegistry registry) {
        for (Event event : Event.values()) { // all of them now, so the chart shows 0 instead of nothing
            counters.put(event, Counter.builder("skyflow.bookings")
                    .description("What happened to bookings")
                    .tag("event", event.name().toLowerCase())
                    .register(registry));
        }
    }

    /** Counts only once the change is really saved: a rolled back booking never happened. */
    void count(Event event) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            counters.get(event).increment();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                counters.get(event).increment();
            }
        });
    }
}
