package com.skyflow.api.auth;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for the lock-out timing, with a clock we can move forward by hand. */
class LoginThrottleTest {

    /** A clock that only moves when the test says so. */
    private static final class ManualClock extends Clock {
        private Instant now = Instant.parse("2026-12-22T12:00:00Z");

        void advance(Duration duration) { now = now.plus(duration); }
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    private final ManualClock clock = new ManualClock();
    private final LoginThrottle throttle = new LoginThrottle(clock);

    private void fail(int times) {
        for (int i = 0; i < times; i++) {
            throttle.recordFailure("ada@example.com");
        }
    }

    @Test
    void fourFailuresAreFine() {
        fail(4);
        assertThat(throttle.lockedFor("ada@example.com")).isEmpty();
    }

    @Test
    void fifthFailureLocksUntilTheWindowEnds() {
        fail(1);
        clock.advance(Duration.ofMinutes(5));
        fail(4);

        // The 15 minutes count from the FIRST failure, so 10 minutes are left
        assertThat(throttle.lockedFor("ada@example.com")).contains(Duration.ofMinutes(10));

        clock.advance(Duration.ofMinutes(10));
        assertThat(throttle.lockedFor("ada@example.com")).isEmpty();
    }

    @Test
    void oldFailuresAreForgotten() {
        fail(4);
        clock.advance(Duration.ofMinutes(16)); // window over
        fail(1);                               // counts as the first of a new window

        assertThat(throttle.lockedFor("ada@example.com")).isEmpty();
    }

    @Test
    void successClearsTheCount() {
        fail(4);
        throttle.recordSuccess("ada@example.com");
        fail(4);

        assertThat(throttle.lockedFor("ada@example.com")).isEmpty();
    }

    @Test
    void eachEmailCountsSeparately() {
        fail(5);
        assertThat(throttle.lockedFor("ada@example.com")).isPresent();
        assertThat(throttle.lockedFor("bob@example.com")).isEmpty();
    }
}
