package com.skyflow.api.booking;

import com.skyflow.api.FixedClockConfiguration;
import com.skyflow.api.TestcontainersConfiguration;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves a flight can never be oversold, even when many people book at the same instant.
 *
 * Unlike the other integration tests, this one starts the REAL web server on a random
 * port and sends real HTTP requests from many threads at once, like real users.
 * Race conditions depend on timing, so each scenario is repeated.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"skyflow.booking.expiry-job.enabled=false",
                "spring.flyway.locations=classpath:db/migration"}) // no demo flights, like IntegrationTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
@Sql(scripts = "/reset-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ConcurrencyTest {

    private static final int PEOPLE = 10;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @RepeatedTest(3)
    void tenPeopleRaceForThreeSeatsOneSeatEach() throws Exception {
        // SF103 has 3 seats left (see reset-test-data.sql)
        List<Integer> statuses = race("SF103", PEOPLE, 1);

        assertThat(count(statuses, 201)).as("bookings that succeeded").isEqualTo(3);
        assertThat(count(statuses, 409)).as("people told 'not enough seats'").isEqualTo(7);
        assertThat(seatsLeft("SF103")).as("seats left").isZero();
        assertThat(bookedSeats("SF103")).as("seats actually sold").isEqualTo(3);
    }

    @RepeatedTest(3)
    void tenPeopleRaceForThreeSeatsTwoSeatsEach() throws Exception {
        List<Integer> statuses = race("SF103", PEOPLE, 2);

        assertThat(count(statuses, 201)).as("bookings that succeeded").isEqualTo(1);
        assertThat(count(statuses, 409)).as("people told 'not enough seats'").isEqualTo(9);
        assertThat(seatsLeft("SF103")).as("seats left").isEqualTo(1);
        assertThat(bookedSeats("SF103")).as("seats actually sold").isEqualTo(2);
    }

    /**
     * Fires `people` booking requests at the same instant and returns their HTTP status codes.
     */
    private List<Integer> race(String flightNumber, int people, int seatsEach) throws Exception {
        String body = bookingJson(flightId(flightNumber), seatsEach);
        ExecutorService pool = Executors.newFixedThreadPool(people);
        CountDownLatch ready = new CountDownLatch(people);   // everyone is in position
        CountDownLatch startingGun = new CountDownLatch(1);  // GO!

        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            results.add(pool.submit(() -> {
                HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/bookings"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                ready.countDown();
                startingGun.await(); // wait here until every thread is ready
                return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            }));
        }

        ready.await();          // all 10 threads are waiting at the line...
        startingGun.countDown(); // ...fire!

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> result : results) {
            statuses.add(result.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return statuses;
    }

    private static String bookingJson(long flightId, int seats) {
        StringBuilder passengers = new StringBuilder();
        for (int i = 0; i < seats; i++) {
            if (i > 0) passengers.append(',');
            passengers.append("{\"firstName\":\"Racer\",\"lastName\":\"Number").append(i)
                    .append("\",\"dateOfBirth\":\"1990-01-01\"}");
        }
        return "{\"flightId\":" + flightId + ",\"contactEmail\":\"race@example.com\",\"passengers\":["
                + passengers + "]}";
    }

    private static long count(List<Integer> statuses, int status) {
        return statuses.stream().filter(s -> s == status).count();
    }

    private long flightId(String flightNumber) {
        return jdbc.queryForObject("SELECT id FROM flights WHERE flight_number = ?", Long.class, flightNumber);
    }

    private int seatsLeft(String flightNumber) {
        return jdbc.queryForObject("SELECT available_seats FROM flights WHERE flight_number = ?",
                Integer.class, flightNumber);
    }

    private int bookedSeats(String flightNumber) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(b.passenger_count), 0) FROM bookings b
                JOIN flights f ON f.id = b.flight_id
                WHERE f.flight_number = ? AND b.status IN ('HELD', 'CONFIRMED')
                """, Integer.class, flightNumber);
    }
}
