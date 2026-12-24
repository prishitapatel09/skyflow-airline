package com.skyflow.api.auth;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * The "wallet": the key card travels in a cookie the browser sends back by itself.
 *
 * - HttpOnly: JavaScript can't read it, so an XSS bug can't steal the key card
 *   (a token in localStorage CAN be read by any script on the page).
 * - SameSite=Strict: the browser only sends it on requests from our own site,
 *   so another site can't make your browser act as you (CSRF).
 * - Secure: HTTPS only (switched on when hosted).
 * - Max-Age: the browser drops it when the key card expires anyway.
 */
@Component
public class AuthCookies {

    public static final String NAME = "skyflow_token";

    private final AuthProperties properties;

    public AuthCookies(AuthProperties properties) {
        this.properties = properties;
    }

    public ResponseCookie withToken(String token) {
        return build(token, properties.tokenTtl());
    }

    /** Same cookie, empty and already expired: the browser deletes it. */
    public ResponseCookie cleared() {
        return build("", Duration.ZERO);
    }

    private ResponseCookie build(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAge)
                .build();
    }
}
