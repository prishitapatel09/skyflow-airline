package com.skyflow.api.booking;

import com.skyflow.api.common.ConflictException;
import com.skyflow.api.email.EmailKind;
import com.skyflow.api.email.EmailOutbox;
import com.skyflow.api.payment.PaymentGateway;
import com.skyflow.api.payment.StripeEvent;
import com.skyflow.api.payment.StripeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Paying for a HELD booking with Stripe.
 *
 * 1. startPayment: ask Stripe for a PaymentIntent; the browser shows Stripe's card form
 * 2. Stripe charges the card and calls our webhook
 * 3. paymentSucceeded: the ONLY place a booking becomes CONFIRMED. We never trust the
 *    browser saying "I paid": it could be faked, or the tab closed before telling us.
 */
@Service
public class BookingPaymentService {

    private static final Logger log = LoggerFactory.getLogger(BookingPaymentService.class);

    private final BookingService bookingService;
    private final BookingRepository bookings;
    private final PaymentGateway payments;
    private final ProcessedStripeEvents processedEvents;
    private final StripeProperties stripe;
    private final Clock clock;
    private final EmailOutbox emails;
    private final BookingMetrics metrics;

    public BookingPaymentService(BookingService bookingService, BookingRepository bookings, PaymentGateway payments,
                                 ProcessedStripeEvents processedEvents, StripeProperties stripe, Clock clock,
                                 EmailOutbox emails, BookingMetrics metrics) {
        this.bookingService = bookingService;
        this.bookings = bookings;
        this.payments = payments;
        this.processedEvents = processedEvents;
        this.stripe = stripe;
        this.clock = clock;
        this.emails = emails;
        this.metrics = metrics;
    }

    @Transactional
    public PaymentStartResponse startPayment(String reference, String lastName) {
        Booking booking = bookingService.findOwnedBooking(reference, lastName, true);
        switch (booking.getStatus()) {
            case HELD -> {
                if (!booking.isHoldActive(clock.instant())) {
                    throw new ConflictException(BookingService.holdExpiredMessage(booking));
                }
            }
            case CONFIRMED -> throw new ConflictException("Booking " + booking.getReference() + " is already paid");
            case EXPIRED -> throw new ConflictException(BookingService.holdExpiredMessage(booking));
            case CANCELLED -> throw new ConflictException("Booking " + booking.getReference() + " is cancelled");
        }

        long cents = amountInCents(booking);
        // IDEMPOTENCY: one key per booking. A second click, a refresh or a retry sends the
        // same key, and Stripe hands back the SAME PaymentIntent instead of making a new one.
        PaymentGateway.CreatedPayment payment =
                payments.createPayment(booking.getReference(), cents, "skyflow-payment-" + booking.getReference());
        booking.attachPayment(payment.paymentIntentId());
        return new PaymentStartResponse(payment.clientSecret(), stripe.publishableKey(), cents, "usd");
    }

    /**
     * Stripe says a payment succeeded (webhook). Runs in ONE transaction: if anything fails,
     * the "already handled" mark is rolled back too, so Stripe's retry gets a fresh try.
     */
    @Transactional
    public void paymentSucceeded(StripeEvent event) {
        if (event.site() != null && !event.site().equals(stripe.site())) {
            // Without this check, the laptop would refund the online site's payments as "unknown booking"
            log.info("Stripe event {} belongs to the Skyflow called {}: not ours", event.id(), event.site());
            return;
        }
        Instant now = clock.instant();
        if (!processedEvents.firstTime(event.id(), event.type(), now)) {
            log.info("Stripe event {} was already handled: ignoring the repeat", event.id());
            return;
        }

        // Lock the booking (same row lock as cancel and the expiry job: only one of them at a time)
        Optional<Booking> found = event.bookingReference() == null
                ? Optional.empty()
                : bookings.lockByReference(event.bookingReference());

        if (found.isEmpty()) {
            refund(event, "no booking with reference " + event.bookingReference());
            return;
        }
        Booking booking = found.get();

        if (booking.getStatus() == BookingStatus.CONFIRMED && event.paymentIntentId().equals(booking.getPaymentIntentId())) {
            return; // already confirmed by this payment
        }
        if (booking.getStatus() != BookingStatus.HELD) {
            // The 7A twist: paid at the last second, but the expiry job (or a cancel) got there
            // first and the seats are gone. Keep the customer's money? No: refund it.
            refund(event, "booking " + booking.getReference() + " is " + booking.getStatus());
            booking.markRefunded(now);
            return;
        }
        if (event.amountReceived() != amountInCents(booking)) {
            refund(event, "amount " + event.amountReceived() + " doesn't match the booking total");
            booking.markRefunded(now);
            return;
        }

        // Still HELD means the seats are still ours, even if the deadline passed a moment ago
        // and the job hasn't run yet: nobody else can have them, so confirming is safe.
        booking.attachPayment(event.paymentIntentId());
        booking.markPaid(now);
        metrics.count(BookingMetrics.Event.CONFIRMED);
        // Same transaction: if this commit fails, there's no email for a booking that isn't confirmed
        emails.add(booking.getId(), EmailKind.BOOKING_CONFIRMED, now);
        log.info("Booking {} paid and confirmed", booking.getReference());
    }

    private void refund(StripeEvent event, String reason) {
        log.warn("Refunding payment {}: {}", event.paymentIntentId(), reason);
        payments.refund(event.paymentIntentId(), BookingService.refundKey(event.paymentIntentId()));
    }

    /** Stripe counts in cents: $289.00 -> 28900. */
    static long amountInCents(Booking booking) {
        return booking.getTotalPrice().movePointRight(2).longValueExact();
    }
}
