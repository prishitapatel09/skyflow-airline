package com.skyflow.api.common;

/** The request is valid but breaks a business rule (sold out, already cancelled...) -> 409. */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
