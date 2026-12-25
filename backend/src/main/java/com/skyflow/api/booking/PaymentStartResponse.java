package com.skyflow.api.booking;

/**
 * What the browser needs to show Stripe's card form for this booking.
 *
 * @param clientSecret   lets the browser finish THIS one payment (not a key to our account)
 * @param publishableKey our public Stripe key (pk_test_...)
 */
public record PaymentStartResponse(String clientSecret, String publishableKey, long amountInCents, String currency) {
}
