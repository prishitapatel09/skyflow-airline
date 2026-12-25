package com.skyflow.api.payment;

/**
 * Everything we ask Stripe to do over the network, behind one small interface.
 * The app uses StripePaymentGateway; tests swap in a fake, so they never call Stripe.
 *
 * Both methods take an IDEMPOTENCY KEY: if the same key is sent twice (say the
 * first answer got lost and we retried), Stripe returns the first result instead
 * of creating a second payment or a second refund.
 */
public interface PaymentGateway {

    /** A payment Stripe is ready to collect. The client secret lets the browser finish it. */
    record CreatedPayment(String paymentIntentId, String clientSecret) {
    }

    CreatedPayment createPayment(String bookingReference, long amountInCents, String idempotencyKey);

    void refund(String paymentIntentId, String idempotencyKey);
}
