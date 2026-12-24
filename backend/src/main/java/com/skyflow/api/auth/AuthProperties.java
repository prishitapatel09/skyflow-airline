package com.skyflow.api.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Login settings from application.properties ("skyflow.auth.*").
 *
 * @param jwtSecret    the key that signs key cards. Anyone who has it can make
 *                     valid key cards, so in production it comes from an
 *                     environment variable and is never committed.
 * @param tokenTtl     how long a key card works (short, because a JWT can't be
 *                     taken back once it's handed out)
 * @param cookieSecure send the cookie over HTTPS only. Off for localhost
 *                     (plain http), on when hosted.
 */
@ConfigurationProperties(prefix = "skyflow.auth")
public record AuthProperties(String jwtSecret, Duration tokenTtl, boolean cookieSecure) {

    public AuthProperties {
        // HS256 needs a key of at least 256 bits (32 bytes). Fail at startup, not at first login.
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("skyflow.auth.jwt-secret must be at least 32 bytes long");
        }
        if (tokenTtl == null) {
            tokenTtl = Duration.ofHours(1);
        }
    }
}
