-- V7: Stripe payments.

-- Which Stripe PaymentIntent pays for this booking, and when money came in / went back.
ALTER TABLE bookings ADD COLUMN payment_intent_id VARCHAR(255) UNIQUE;
ALTER TABLE bookings ADD COLUMN paid_at TIMESTAMPTZ;
ALTER TABLE bookings ADD COLUMN refunded_at TIMESTAMPTZ;

-- Every Stripe webhook event we've handled. Stripe delivers events "at least once",
-- so the same event can arrive twice: the PRIMARY KEY makes the second one a no-op.
CREATE TABLE stripe_events (
    event_id    VARCHAR(255) PRIMARY KEY, -- e.g. evt_3Qx...
    type        VARCHAR(100) NOT NULL,    -- e.g. payment_intent.succeeded
    received_at TIMESTAMPTZ  NOT NULL
);
