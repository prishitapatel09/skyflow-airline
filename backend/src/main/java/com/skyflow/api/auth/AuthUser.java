package com.skyflow.api.auth;

/**
 * Who is making this request, read from a valid key card (JWT).
 * Controllers get it with @AuthenticationPrincipal AuthUser user
 * (null when nobody is logged in).
 */
public record AuthUser(long id, String name) {
}
