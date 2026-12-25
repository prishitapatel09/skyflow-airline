package com.skyflow.api.email;

/**
 * What travels through RabbitMQ: just "which note to handle". The worker reads everything
 * else (names, flight, price) fresh from Postgres, which stays the one source of truth.
 * Sent as JSON, e.g. {"outboxId":12,"kind":"BOOKING_CONFIRMED","bookingReference":"XS66RJ"}
 */
public record EmailMessage(long outboxId, EmailKind kind, String bookingReference) {
}
