package com.skyflow.api.auth;

import jakarta.validation.constraints.NotBlank;

/** DTO for POST /api/auth/login. */
public record LoginRequest(@NotBlank String email, @NotBlank String password) {

    public LoginRequest {
        email = email == null ? null : email.trim();
    }
}
