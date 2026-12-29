package com.skyflow.api.flight;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Keeps the demo website full of flights: always the next 90 days, whatever today is.
 *
 * It runs before the website opens (so the very first visitor finds flights) and every few hours
 * after that. Every copy may run it, not only the leader: flights that exist are left alone.
 * The SQL is in db/demo/R__demo_flights.sql.
 */
@Component
@ConditionalOnProperty(name = "skyflow.demo-flights.enabled", havingValue = "true")
class DemoFlights {

    private static final Logger log = LoggerFactory.getLogger(DemoFlights.class);

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final int daysAhead;

    DemoFlights(JdbcTemplate jdbc, Clock clock, @Value("${skyflow.demo-flights.days-ahead}") int daysAhead) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.daysAhead = daysAhead;
    }

    @PostConstruct
    @Scheduled(fixedDelayString = "6h", initialDelayString = "6h")
    void addMissing() {
        LocalDate today = LocalDate.now(clock); // UTC, where the new day starts before it does in the US
        LocalDate lastDay = today.plusDays(daysAhead);
        // A quick look first: this runs on every start, and usually there is nothing to do.
        // Each day is added as a whole, so one flight on the last day means they are all there.
        Boolean complete = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM flights
                               WHERE flight_number = 'SF1010'
                                 AND departure_time >= ?::date AT TIME ZONE 'America/New_York')
                """, Boolean.class, lastDay);
        if (Boolean.TRUE.equals(complete)) {
            return;
        }
        Integer added = jdbc.queryForObject("SELECT add_demo_flights(?, ?)", Integer.class, today.minusDays(1), lastDay);
        log.info("Added {} demo flights, up to {}", added, lastDay);
    }
}
