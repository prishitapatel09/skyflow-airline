package com.skyflow.api.booking;

/**
 * HELD       seats taken, waiting for payment until holdExpiresAt
 * CONFIRMED  paid
 * CANCELLED  cancelled by the customer (seats given back)
 * EXPIRED    not paid in time (seats given back by HoldExpiryJob)
 */
public enum BookingStatus {
    HELD,
    CONFIRMED,
    CANCELLED,
    EXPIRED
}
