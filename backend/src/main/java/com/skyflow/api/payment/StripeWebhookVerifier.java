package com.skyflow.api.payment;

import com.skyflow.api.common.BadRequestException;
import com.skyflow.api.common.ServiceUnavailableException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.net.Webhook;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;

/**
 * Checks that a webhook call really comes from Stripe, then reads it.
 *
 * Stripe signs every call: header "Stripe-Signature: t=<time>,v1=<signature>",
 * where signature = HMAC-SHA256(webhook secret, "<time>.<body>").
 * Only Stripe and we know the secret, so nobody else can make a valid signature,
 * and the time inside stops an old, captured call from being replayed later.
 */
@Component
public class StripeWebhookVerifier {

    private static final long TOLERANCE_SECONDS = 300; // Stripe's recommended 5 minutes

    private final StripeProperties properties;

    public StripeWebhookVerifier(StripeProperties properties) {
        this.properties = properties;
    }

    public StripeEvent verify(String payload, String signatureHeader) {
        if (!properties.webhooksConfigured()) {
            throw new ServiceUnavailableException("Stripe webhooks are not set up (STRIPE_WEBHOOK_SECRET is missing)");
        }
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new BadRequestException("Missing Stripe-Signature header");
        }
        try {
            // The REAL clock on purpose: the signature time is real time, even in tests with a frozen app clock
            Webhook.Signature.verifyHeader(payload, signatureHeader, properties.webhookSecret(),
                    TOLERANCE_SECONDS, Clock.systemUTC());
        } catch (SignatureVerificationException e) {
            throw new BadRequestException("Invalid Stripe signature");
        }
        return parse(payload);
    }

    /** Read the event straight from the JSON (works whatever API version the event was sent with). */
    static StripeEvent parse(String payload) {
        try {
            JsonNode event = JsonMapper.shared().readTree(payload);
            JsonNode object = event.path("data").path("object");
            JsonNode reference = object.path("metadata").path("booking_reference");
            JsonNode site = object.path("metadata").path("site");
            String id = event.path("id").asString();
            String type = event.path("type").asString();
            String paymentIntentId = object.path("id").asString();
            if (id.isBlank() || type.isBlank() || paymentIntentId.isBlank()) {
                throw new BadRequestException("Unreadable Stripe event");
            }
            return new StripeEvent(id, type, paymentIntentId,
                    reference.isMissingNode() ? null : reference.asString(),
                    site.isMissingNode() ? null : site.asString(),
                    object.path("amount_received").asLong());
        } catch (RuntimeException e) {
            throw new BadRequestException("Unreadable Stripe event");
        }
    }
}
