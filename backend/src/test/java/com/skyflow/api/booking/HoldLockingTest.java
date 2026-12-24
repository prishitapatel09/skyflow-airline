package com.skyflow.api.booking;

import com.jayway.jsonpath.JsonPath;
import com.skyflow.api.FixedClockConfiguration;
import com.skyflow.api.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The row lock, tested with two real transactions running at the same time.
 *
 * "Someone else" runs on a second thread with its own database connection and
 * keeps its transaction open on purpose, so we can see what the other side does
 * while the row is locked.
 */
class HoldLockingTest extends IntegrationTest {

    private static final long HOLD_OPEN_MS = 600;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private TransactionTemplate transaction;

    private final ExecutorService otherThread = Executors.newSingleThreadExecutor();

    @AfterEach
    void stopThread() {
        otherThread.shutdownNow();
    }

    private String holdTwoSeatsOnSf101() throws Exception {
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
                                """.formatted(flightId("SF101"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.reference");
    }

    private void deadlinePassed(String reference) {
        jdbc.update("UPDATE bookings SET hold_expires_at = ? WHERE reference = ?",
                Timestamp.from(FixedClockConfiguration.NOW.minus(Duration.ofMinutes(1))), reference);
    }

    /**
     * The race from the story: the expiry job is expiring a booking (and giving its
     * seats back) at the very moment the customer cancels it. Without the lock,
     * both would give the 2 seats back: 4 seats "returned" for 2 taken.
     */
    @Test
    void cancelWaitsForTheExpiryJobThenSeesItExpired() throws Exception {
        String reference = holdTwoSeatsOnSf101();
        deadlinePassed(reference);
        assertThat(seatsLeft("SF101")).isEqualTo(40);

        CountDownLatch jobHasLockedTheRow = new CountDownLatch(1);
        Future<Integer> job = otherThread.submit(() -> transaction.execute(tx -> {
            int expired = bookingService.expireOverdueHolds(100); // joins this transaction
            jobHasLockedTheRow.countDown();
            sleep(HOLD_OPEN_MS); // keep the lock a while before committing
            return expired;
        }));
        assertThat(jobHasLockedTheRow.await(5, TimeUnit.SECONDS)).isTrue();

        long start = System.nanoTime();
        mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lastName\": \"Patel\"}"))
                .andExpect(status().isConflict()); // it saw the job's result: EXPIRED
        long waitedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(job.get(5, TimeUnit.SECONDS)).isEqualTo(1);
        assertThat(waitedMs).as("cancel waited for the job's lock").isGreaterThanOrEqualTo(HOLD_OPEN_MS - 200);
        assertThat(seatsLeft("SF101")).as("seats given back exactly once").isEqualTo(42);
        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE reference = ?", String.class, reference))
                .isEqualTo("EXPIRED");
    }

    /**
     * The other direction: someone is working on a booking (e.g. paying) and holds
     * its lock. The job must not sit there waiting: SKIP LOCKED makes it move on,
     * and the next run (30 s later) looks again.
     */
    @Test
    void theExpiryJobSkipsABookingSomeoneIsWorkingOn() throws Exception {
        String reference = holdTwoSeatsOnSf101();
        deadlinePassed(reference);

        CountDownLatch rowLocked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> payer = otherThread.submit(() -> transaction.executeWithoutResult(tx -> {
            bookingRepository.lockByReference(reference); // SELECT ... FOR UPDATE
            rowLocked.countDown();
            await(release);
        }));
        assertThat(rowLocked.await(5, TimeUnit.SECONDS)).isTrue();

        long start = System.nanoTime();
        int expired = bookingService.expireOverdueHolds(100);
        long tookMs = (System.nanoTime() - start) / 1_000_000;

        release.countDown();
        payer.get(5, TimeUnit.SECONDS);

        assertThat(expired).as("the locked booking was skipped").isZero();
        assertThat(tookMs).as("the job did not wait for the lock").isLessThan(500);
        assertThat(seatsLeft("SF101")).isEqualTo(40);

        // Once the lock is gone, the next run picks it up
        assertThat(bookingService.expireOverdueHolds(100)).isEqualTo(1);
        assertThat(seatsLeft("SF101")).isEqualTo(42);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
