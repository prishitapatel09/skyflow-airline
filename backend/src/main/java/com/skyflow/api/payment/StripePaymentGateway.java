package com.skyflow.api.payment;

import com.skyflow.api.common.ServiceUnavailableException;
import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import org.springframework.stereotype.Component;

/** The real PaymentGateway: calls Stripe's API with our secret key. */
@Component
public class StripePaymentGateway implements PaymentGateway {

    private final StripeProperties properties;
    private final StripeClient stripe;

    public StripePaymentGateway(StripeProperties properties) {
        this.properties = properties;
        this.stripe = properties.paymentsConfigured() ? new StripeClient(properties.secretKey()) : null;
    }

    @Override
    public CreatedPayment createPayment(String bookingReference, long amountInCents, String idempotencyKey) {
        PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(amountInCents) // Stripe counts money in cents: $289.00 -> 28900
                .setCurrency("usd")
                .addPaymentMethodType("card")
                // So the webhook can tell us WHICH booking was paid
                .putMetadata("booking_reference", bookingReference)
                .putMetadata("site", properties.site())
                .build();
        try {
            PaymentIntent intent = client().paymentIntents().create(params, withKey(idempotencyKey));
            return new CreatedPayment(intent.getId(), intent.getClientSecret());
        } catch (StripeException e) {
            throw new ServiceUnavailableException("The payment service is not available right now. Please try again.");
        }
    }

    @Override
    public void refund(String paymentIntentId, String idempotencyKey) {
        RefundCreateParams params = RefundCreateParams.builder().setPaymentIntent(paymentIntentId).build();
        try {
            client().refunds().create(params, withKey(idempotencyKey));
        } catch (StripeException e) {
            // Thrown on purpose: the caller's transaction rolls back, and Stripe retries the webhook later
            throw new ServiceUnavailableException("Could not refund payment " + paymentIntentId + " right now");
        }
    }

    private StripeClient client() {
        if (stripe == null) {
            throw new ServiceUnavailableException(
                    "Payments are not set up yet: add the Stripe test keys (see backend/.env.example)");
        }
        return stripe;
    }

    private static RequestOptions withKey(String idempotencyKey) {
        return RequestOptions.builder().setIdempotencyKey(idempotencyKey).build();
    }

    boolean isConfigured() {
        return properties.paymentsConfigured();
    }
}
