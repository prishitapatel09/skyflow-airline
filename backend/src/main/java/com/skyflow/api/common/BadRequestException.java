package com.skyflow.api.common;

/** The request itself doesn't make sense -> 400. */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
