package com.skyflow.api.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Stripe keys ("skyflow.stripe.*"), read from environment variables or backend/.env.
 * Never committed: see backend/.env.example.
 *
 * @param secretKey      sk_test_...  lets OUR SERVER create payments and refunds. Secret.
 * @param publishableKey pk_test_...  lets the BROWSER show Stripe's card form. Safe to share.
 * @param webhookSecret  whsec_...    checks that webhook calls really come from Stripe. Secret.
 */
@ConfigurationProperties(prefix = "skyflow.stripe")
public record StripeProperties(String secretKey, String publishableKey, String webhookSecret) {

    public boolean paymentsConfigured() {
        return notBlank(secretKey) && notBlank(publishableKey);
    }

    public boolean webhooksConfigured() {
        return notBlank(webhookSecret);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
