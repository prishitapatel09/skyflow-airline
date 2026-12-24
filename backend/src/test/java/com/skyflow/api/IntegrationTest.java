package com.skyflow.api;

import com.skyflow.api.auth.LoginThrottle;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base class for integration tests: the whole real app + the temporary database.
 *
 * - @SpringBootTest: starts the real Spring app (controllers, services, repositories...)
 * - @AutoConfigureMockMvc: gives us MockMvc to send HTTP requests without a network
 * - TestcontainersConfiguration: the temporary PostgreSQL (Step 4.1)
 * - FixedClockConfiguration: "now" is always 2026-12-22 12:00 UTC
 * - @Sql: resets the data before every test
 * - the hold expiry job is off: tests call BookingService.expireOverdueHolds themselves,
 *   at exact moments, instead of a timer firing at random points mid-test
 *
 * Every class that extends this shares ONE running app and ONE database container.
 */
@SpringBootTest(properties = "skyflow.booking.expiry-job.enabled=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
@Sql(scripts = "/reset-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    private LoginThrottle loginThrottle;

    /** Failed-login counts live in memory, not the database, so the SQL reset can't clear them. */
    @BeforeEach
    void forgetFailedLogins() {
        loginThrottle.clear();
    }

    /** Database ids are assigned by PostgreSQL, so look them up instead of guessing. */
    protected long flightId(String flightNumber) {
        return jdbc.queryForObject("SELECT id FROM flights WHERE flight_number = ?", Long.class, flightNumber);
    }

    protected int seatsLeft(String flightNumber) {
        return jdbc.queryForObject("SELECT available_seats FROM flights WHERE flight_number = ?",
                Integer.class, flightNumber);
    }

    protected int bookingCount() {
        return jdbc.queryForObject("SELECT count(*) FROM bookings", Integer.class);
    }
}
