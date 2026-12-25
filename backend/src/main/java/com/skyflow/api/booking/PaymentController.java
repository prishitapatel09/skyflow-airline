package com.skyflow.api.booking;

import com.skyflow.api.payment.StripeEvent;
import com.skyflow.api.payment.StripeWebhookVerifier;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/bookings/{reference}/payment   start paying for a HELD booking (body: {"lastName": "..."})
 *                                          -> the client secret for Stripe's card form
 * POST /api/stripe/webhook                 Stripe tells us what happened (signed)
 */
@RestController
public class PaymentController {

    private final BookingPaymentService paymentService;
    private final StripeWebhookVerifier webhookVerifier;

    public PaymentController(BookingPaymentService paymentService, StripeWebhookVerifier webhookVerifier) {
        this.paymentService = paymentService;
        this.webhookVerifier = webhookVerifier;
    }

    @PostMapping("/api/bookings/{reference}/payment")
    public PaymentStartResponse startPayment(@PathVariable String reference,
                                             @Valid @RequestBody StartPaymentRequest request) {
        return paymentService.startPayment(reference, request.lastName());
    }

    /**
     * The body is taken as the exact raw text: the signature covers those exact bytes,
     * so it must be checked BEFORE anything parses or reformats it.
     */
    @PostMapping("/api/stripe/webhook")
    public ResponseEntity<Void> webhook(@RequestBody String payload,
                                        @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        StripeEvent event = webhookVerifier.verify(payload, signature); // 400 if not really from Stripe
        if ("payment_intent.succeeded".equals(event.type())) {
            paymentService.paymentSucceeded(event);
        }
        // 200 = "got it". Anything else makes Stripe retry later, which is what we want after an error.
        return ResponseEntity.ok().build();
    }
}
