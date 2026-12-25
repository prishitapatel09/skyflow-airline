package com.skyflow.api.common;

/** Something we depend on (e.g. Stripe) isn't available or isn't set up -> 503. */
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}
