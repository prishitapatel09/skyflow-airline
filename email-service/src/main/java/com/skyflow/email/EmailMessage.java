package com.skyflow.email;

/**
 * What arrives from RabbitMQ: which email note to handle. The backend also sends the kind and
 * booking reference (handy when reading a queue by hand), but we only need the id: the
 * rest is asked from the backend, so it's always up to date.
 */
public record EmailMessage(long outboxId) {
}
