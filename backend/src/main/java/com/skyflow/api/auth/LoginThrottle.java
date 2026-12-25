package com.skyflow.api.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Stops password guessing: after 5 wrong passwords for one email within
 * 15 minutes, that email is locked until the 15 minutes are over.
 *
 * The counts live in Redis, not in this server's memory, so:
 * - with several servers, they all share ONE count (5 tries in total, not 5 per server)
 * - restarting a server doesn't wipe the count
 *
 * One Redis key per email, holding the number of failures, with a 15-minute timer (TTL)
 * that starts at the FIRST failure. When the timer ends, Redis deletes the key: count back to 0.
 */
@Component
public class LoginThrottle {

    private static final Logger log = LoggerFactory.getLogger(LoginThrottle.class);

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private final StringRedisTemplate redis;
    private final Duration window;

    @Autowired
    public LoginThrottle(StringRedisTemplate redis) {
        this(redis, WINDOW);
    }

    /** Tests use a short window, so they don't have to wait 15 minutes. */
    LoginThrottle(StringRedisTemplate redis, Duration window) {
        this.redis = redis;
        this.window = window;
    }

    /** How long this email must wait, or empty if it may try now. */
    public Optional<Duration> lockedFor(String email) {
        String key = key(email);
        try {
            String failures = redis.opsForValue().get(key);
            if (failures == null || Integer.parseInt(failures) < MAX_FAILURES) {
                return Optional.empty();
            }
            Duration left = Duration.ofMillis(redis.getExpire(key, TimeUnit.MILLISECONDS));
            return left.isPositive() ? Optional.of(left) : Optional.empty();
        } catch (RuntimeException e) {
            // Trade-off: if Redis is down we let the login through ("fail open") rather than
            // lock everyone out. The password is still checked, and BCrypt keeps guessing slow.
            log.warn("Login limiter unavailable (Redis): {}", e.getMessage());
            return Optional.empty();
        }
    }

    public void recordFailure(String email) {
        String key = key(email);
        try {
            // 1. Create the counter at 0 with its timer, but ONLY if it doesn't exist yet
            //    (SET ... NX EX): the timer starts at the first failure and isn't reset by later ones.
            redis.opsForValue().setIfAbsent(key, "0", window);
            // 2. Add one. INCR is atomic: two failed logins at the same moment on two servers
            //    still count as 2, never 1. (INCR keeps the timer.)
            redis.opsForValue().increment(key);
        } catch (RuntimeException e) {
            log.warn("Could not record a failed login (Redis): {}", e.getMessage());
        }
    }

    public void recordSuccess(String email) {
        try {
            redis.delete(key(email));
        } catch (RuntimeException e) {
            log.warn("Could not reset the failed-login count (Redis): {}", e.getMessage());
        }
    }

    /**
     * The email is hashed, so the Redis keys hold no personal data
     * (anyone who can browse Redis sees "login-failures:3f2a…", not an address).
     */
    static String key(String email) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(email.getBytes(StandardCharsets.UTF_8));
            return "skyflow:login-failures:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available in Java", e);
        }
    }
}
