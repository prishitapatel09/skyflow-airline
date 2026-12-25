package com.skyflow.api;

import com.skyflow.api.payment.PaymentGateway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stands in for Stripe in tests: no network, no keys, and we can see every call.
 * It behaves like Stripe where it matters: the same idempotency key always gets
 * the same payment back.
 */
public class FakePaymentGateway implements PaymentGateway {

    private final Map<String, CreatedPayment> paymentsByKey = new ConcurrentHashMap<>();
    private final Map<String, Long> amountByPaymentIntent = new ConcurrentHashMap<>();
    public final List<String> createKeys = new CopyOnWriteArrayList<>();
    /** "pi_...|idempotency key" for every refund call */
    public final List<String> refunds = new CopyOnWriteArrayList<>();

    @Override
    public CreatedPayment createPayment(String bookingReference, long amountInCents, String idempotencyKey) {
        createKeys.add(idempotencyKey);
        return paymentsByKey.computeIfAbsent(idempotencyKey, key -> {
            String id = "pi_test_" + bookingReference;
            amountByPaymentIntent.put(id, amountInCents);
            return new CreatedPayment(id, id + "_secret_" + paymentsByKey.size());
        });
    }

    @Override
    public void refund(String paymentIntentId, String idempotencyKey) {
        refunds.add(paymentIntentId + "|" + idempotencyKey);
    }

    /** How many different payments were really created (repeats with the same key don't count). */
    public int distinctPayments() {
        return paymentsByKey.size();
    }

    public long amountOf(String paymentIntentId) {
        return amountByPaymentIntent.get(paymentIntentId);
    }

    public void reset() {
        paymentsByKey.clear();
        amountByPaymentIntent.clear();
        createKeys.clear();
        refunds.clear();
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {
        @Bean
        @Primary
        FakePaymentGateway fakePaymentGateway() {
            return new FakePaymentGateway();
        }
    }
}
