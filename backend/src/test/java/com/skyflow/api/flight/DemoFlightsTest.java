package com.skyflow.api.flight;

import com.skyflow.api.FixedClockConfiguration;
import com.skyflow.api.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class DemoFlightsTest extends IntegrationTest {

    private static final int FLIGHTS_PER_DAY = 90;

    // "Now" is Dec 22, 2026. Days: yesterday, today and 2 ahead = 4
    private final Clock today = Clock.fixed(FixedClockConfiguration.NOW, ZoneOffset.UTC);

    @BeforeEach
    void createTheFunction() throws Exception {
        jdbc.execute(new ClassPathResource("db/demo/R__demo_flights.sql").getContentAsString(StandardCharsets.UTF_8));
    }

    @AfterEach
    void removeTheDemoFlights() {
        jdbc.update("DELETE FROM flights WHERE flight_number ~ '^SF1[0-9]{3}$'");
    }

    private int demoFlights() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM flights WHERE flight_number ~ '^SF1[0-9]{3}$'", Integer.class);
    }

    @Test
    void fillsTheComingDaysOnceAndLeavesBookedSeatsAlone() {
        DemoFlights demo = new DemoFlights(jdbc, today, 2);
        demo.addMissing();
        assertThat(demoFlights()).isEqualTo(4 * FLIGHTS_PER_DAY);

        jdbc.update("UPDATE flights SET available_seats = 1 WHERE flight_number = 'SF1010'"); // people booked
        demo.addMissing();

        assertThat(demoFlights()).isEqualTo(4 * FLIGHTS_PER_DAY);
        assertThat(jdbc.queryForList("SELECT DISTINCT available_seats FROM flights WHERE flight_number = 'SF1010'",
                Integer.class)).containsExactly(1);
    }

    @Test
    void addsOneMoreDayEveryDay() {
        new DemoFlights(jdbc, today, 2).addMissing();

        new DemoFlights(jdbc, Clock.offset(today, Duration.ofDays(1)), 2).addMissing();

        assertThat(demoFlights()).isEqualTo(5 * FLIGHTS_PER_DAY);
    }
}
