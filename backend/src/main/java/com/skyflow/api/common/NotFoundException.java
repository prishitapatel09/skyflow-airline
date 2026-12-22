package com.skyflow.api.common;

/** Something the client asked for doesn't exist -> 404. */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
