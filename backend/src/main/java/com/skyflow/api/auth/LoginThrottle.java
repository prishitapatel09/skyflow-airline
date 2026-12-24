package com.skyflow.api.auth;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stops password guessing: after 5 wrong passwords for one email within
 * 15 minutes, that email is locked until the 15 minutes are over.
 *
 * Trade-off: the counts live in this server's memory. That's fine for one
 * server, but with several servers each would count on its own, and a restart
 * forgets everything. A shared store (Redis, Phase 7) fixes both.
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private record Failures(int count, Instant firstAt) {
    }

    private final Map<String, Failures> failuresByEmail = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** How long this email must wait, or empty if it may try now. */
    public Optional<Duration> lockedFor(String email) {
        Failures failures = failuresByEmail.get(email);
        if (failures == null || failures.count() < MAX_FAILURES) {
            return Optional.empty();
        }
        Duration left = Duration.between(clock.instant(), failures.firstAt().plus(WINDOW));
        return left.isPositive() ? Optional.of(left) : Optional.empty();
    }

    public void recordFailure(String email) {
        Instant now = clock.instant();
        // merge = atomic "read, change, write back", safe when many logins happen at once
        failuresByEmail.merge(email, new Failures(1, now), (old, one) ->
                old.firstAt().plus(WINDOW).isAfter(now)
                        ? new Failures(old.count() + 1, old.firstAt()) // same 15-minute window
                        : one);                                        // window over: start again
    }

    public void recordSuccess(String email) {
        failuresByEmail.remove(email);
    }

    /** Forget everything (used by tests, so one test's failures don't leak into the next). */
    public void clear() {
        failuresByEmail.clear();
    }
}
