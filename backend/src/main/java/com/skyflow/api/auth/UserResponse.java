package com.skyflow.api.auth;

/** DTO: what the API shows about an account. Never the password hash. */
public record UserResponse(long id, String name, String email) {

    static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getName(), user.getEmail());
    }
}
