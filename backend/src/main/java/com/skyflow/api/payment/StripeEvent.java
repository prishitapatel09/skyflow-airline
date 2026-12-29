package com.skyflow.api.payment;

/**
 * The parts of a Stripe webhook event we use.
 *
 * @param id               evt_..., unique per event (used to ignore repeats)
 * @param type             e.g. "payment_intent.succeeded"
 * @param paymentIntentId  pi_...
 * @param bookingReference from the metadata we attached when creating the payment
 * @param site             which Skyflow created the payment (also metadata); null if it doesn't say
 * @param amountReceived   in cents
 */
public record StripeEvent(String id, String type, String paymentIntentId, String bookingReference,
                          String site, long amountReceived) {
}
