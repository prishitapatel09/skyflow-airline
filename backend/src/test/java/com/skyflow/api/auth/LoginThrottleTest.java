package com.skyflow.api.auth;

import com.skyflow.api.IntegrationTest;
import com.skyflow.api.RedisDown;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** The login limiter against a real (temporary) Redis. */
class LoginThrottleTest extends IntegrationTest {

    private static final String ADA = "ada@example.com";

    private static void fail(LoginThrottle throttle, int times) {
        for (int i = 0; i < times; i++) {
            throttle.recordFailure(ADA);
        }
    }

    @Test
    void fourFailuresAreFine() {
        LoginThrottle throttle = new LoginThrottle(redis);
        fail(throttle, 4);

        assertThat(throttle.lockedFor(ADA)).isEmpty();
    }

    @Test
    void theFifthFailureLocksForFifteenMinutes() {
        LoginThrottle throttle = new LoginThrottle(redis);
        fail(throttle, 5);

        assertThat(throttle.lockedFor(ADA)).hasValueSatisfying(left ->
                assertThat(left).isBetween(Duration.ofMinutes(14).plusSeconds(50), Duration.ofMinutes(15)));
    }

    @Test
    void theWindowStartsAtTheFirstFailureAndRedisEndsItByItself() throws Exception {
        LoginThrottle throttle = new LoginThrottle(redis, Duration.ofSeconds(2)); // 2 s instead of 15 min
        fail(throttle, 1);
        Thread.sleep(1000);
        fail(throttle, 4); // later failures don't restart the timer

        assertThat(throttle.lockedFor(ADA)).hasValueSatisfying(left ->
                assertThat(left).isLessThanOrEqualTo(Duration.ofSeconds(1)));

        Thread.sleep(1200); // Redis deletes the key when its timer runs out
        assertThat(throttle.lockedFor(ADA)).isEmpty();
        assertThat(redis.hasKey(LoginThrottle.key(ADA))).isFalse();
    }

    @Test
    void allServersShareOneCount() {
        // Two servers = two LoginThrottle objects. Before Redis each counted on its own,
        // so an attacker got 5 tries PER server. Now they add up.
        LoginThrottle serverA = new LoginThrottle(redis);
        LoginThrottle serverB = new LoginThrottle(redis);
        fail(serverA, 3);
        fail(serverB, 2);

        assertThat(serverA.lockedFor(ADA)).isPresent();
        assertThat(serverB.lockedFor(ADA)).isPresent();
    }

    @Test
    void successClearsTheCount() {
        LoginThrottle throttle = new LoginThrottle(redis);
        fail(throttle, 4);
        throttle.recordSuccess(ADA);
        fail(throttle, 4);

        assertThat(throttle.lockedFor(ADA)).isEmpty();
    }

    @Test
    void eachEmailCountsSeparately() {
        LoginThrottle throttle = new LoginThrottle(redis);
        fail(throttle, 5);

        assertThat(throttle.lockedFor(ADA)).isPresent();
        assertThat(throttle.lockedFor("bob@example.com")).isEmpty();
    }

    @Test
    void redisHoldsNoEmailAddresses() {
        fail(new LoginThrottle(redis), 1);

        assertThat(redis.keys("*")).singleElement().asString()
                .startsWith("skyflow:login-failures:")
                .doesNotContain("ada", "example");
    }

    @Test
    void ifRedisIsDownLoginsStillWork() {
        LoginThrottle throttle = new LoginThrottle(RedisDown.template());
        fail(throttle, 10); // no exception

        assertThat(throttle.lockedFor(ADA)).isEmpty(); // fail open: the password check still applies
    }
}
