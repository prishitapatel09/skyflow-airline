package com.skyflow.api.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * DTO for POST /api/auth/register.
 * Password max 72: BCrypt only looks at the first 72 bytes, so longer
 * passwords would silently be cut. We refuse them instead.
 */
public record RegisterRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull @Size(min = 8, max = 72, message = "must be 8 to 72 characters") String password) {

    public RegisterRequest {
        // Forgive stray spaces before the checks run. Never trim the password: spaces can be part of it.
        email = email == null ? null : email.trim();
    }
}
