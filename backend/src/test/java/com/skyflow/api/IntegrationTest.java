package com.skyflow.api;

import com.skyflow.api.email.EmailQueues;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base class for integration tests: the whole real app + the temporary database.
 *
 * - @SpringBootTest: starts the real Spring app (controllers, services, repositories...)
 * - @AutoConfigureMockMvc: gives us MockMvc to send HTTP requests without a network
 * - TestcontainersConfiguration: the temporary PostgreSQL (Step 4.1)
 * - FixedClockConfiguration: "now" is always 2026-12-22 12:00 UTC
 * - @Sql: resets the data before every test
 * - Stripe is replaced by FakePaymentGateway (no network), but webhook signatures are
 *   checked for real: sendStripeEvent signs each event exactly like Stripe does
 * - Flyway loads only db/migration (not the demo flights in db/demo)
 * - Redis, RabbitMQ's email queues and the Mailpit inbox are emptied before every test, like the database
 * - the email relay is off: tests call OutboxRelay.publishPending() when they want emails sent
 * - the hold expiry job is off: tests call BookingService.expireOverdueHolds themselves,
 *   at exact moments, instead of a timer firing at random points mid-test
 *
 * Every class that extends this shares ONE running app and ONE database container.
 */
@SpringBootTest(properties = {
        "skyflow.booking.expiry-job.enabled=false",
        "skyflow.email.relay.enabled=false", // tests call OutboxRelay.publishPending() themselves
        "spring.rabbitmq.listener.simple.retry.initial-interval=20ms", // retry fast: no 2 s, 6 s, 18 s waits
        "spring.rabbitmq.listener.simple.retry.max-interval=50ms",
        "spring.flyway.locations=classpath:db/migration", // no demo flights: exact, known data
        "skyflow.stripe.publishable-key=pk_test_fake",
        "skyflow.stripe.webhook-secret=" + IntegrationTest.WEBHOOK_SECRET})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class, FakePaymentGateway.Config.class})
@Sql(scripts = "/reset-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
public abstract class IntegrationTest {

    protected static final String WEBHOOK_SECRET = "whsec_test_only_not_a_real_secret";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate redis;

    @Autowired
    protected FakePaymentGateway stripe;

    @Autowired
    protected MailpitContainer mailpit;

    @Autowired
    protected AmqpAdmin rabbitAdmin;

    /**
     * Redis (cached searches, failed-login counts) is not reset by the SQL script,
     * so empty it too: a copy cached by one test must not leak into the next.
     */
    @BeforeEach
    void resetRedisAndStripe() {
        redis.execute((RedisConnection connection) -> {
            connection.serverCommands().flushDb();
            return null;
        });
        stripe.reset();
        mailpit.deleteAll();
        rabbitAdmin.purgeQueue(EmailQueues.QUEUE);
        rabbitAdmin.purgeQueue(EmailQueues.FAILED_QUEUE);
    }

    // ---- Payments ----

    protected ResultActions startPayment(String reference, String lastName) throws Exception {
        return mockMvc.perform(post("/api/bookings/{ref}/payment", reference)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lastName\": \"" + lastName + "\"}"));
    }

    /** POST an event to our webhook, signed like Stripe signs it: HMAC-SHA256(secret, "time.body"). */
    protected ResultActions sendStripeEvent(String json) throws Exception {
        long time = Instant.now().getEpochSecond(); // REAL time: signatures older than 5 minutes are refused
        String signature = hmacSha256Hex(WEBHOOK_SECRET, time + "." + json);
        return mockMvc.perform(post("/api/stripe/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", "t=" + time + ",v1=" + signature)
                .content(json));
    }

    /** The JSON Stripe sends when a payment succeeds (only the fields we read). */
    protected static String paymentSucceeded(String eventId, String paymentIntentId, String reference, long cents) {
        return """
                {"id": "%s", "type": "payment_intent.succeeded",
                 "data": {"object": {"id": "%s", "object": "payment_intent", "amount_received": %d,
                                     "metadata": {"booking_reference": "%s"}}}}
                """.formatted(eventId, paymentIntentId, cents, reference);
    }

    /** The whole happy path: start paying, then Stripe reports success. */
    protected void payFor(String reference, String lastName) throws Exception {
        startPayment(reference, lastName).andExpect(status().isOk());
        String paymentIntent = "pi_test_" + reference;
        sendStripeEvent(paymentSucceeded("evt_paid_" + reference, paymentIntent, reference, stripe.amountOf(paymentIntent)))
                .andExpect(status().isOk());
    }

    /** Books 2 seats (the Patels, $289 each) on a flight: the booking starts HELD. Returns its reference. */
    protected String holdTwoSeats(String flightNumber) throws Exception {
        String body = mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "flightId": %d,
                                  "contactEmail": "prishita@example.com",
                                  "passengers": [
                                    { "firstName": "Prishita", "lastName": "Patel", "dateOfBirth": "2002-05-14" },
                                    { "firstName": "Asha",     "lastName": "Patel", "dateOfBirth": "1975-09-02" }
                                  ]
                                }
                                """.formatted(flightId(flightNumber))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.reference");
    }

    /** Pretend the 10 minutes are over, by moving the deadline into the past. */
    protected void moveDeadlineIntoThePast(String reference) {
        jdbc.update("UPDATE bookings SET hold_expires_at = ? WHERE reference = ?",
                Timestamp.from(FixedClockConfiguration.NOW.minus(Duration.ofMinutes(1))), reference);
    }

    protected String statusOf(String reference) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE reference = ?", String.class, reference);
    }

    private static String hmacSha256Hex(String secret, String message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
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
