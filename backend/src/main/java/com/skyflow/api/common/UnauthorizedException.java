package com.skyflow.api.common;

/** Not logged in, or the login details are wrong -> 401. */
public class UnauthorizedException extends RuntimeException {
    public UnauthorizedException(String message) {
        super(message);
    }
}
