-- V8: the email "outbox" (Phase 8).
--
-- When a booking is confirmed or cancelled, we write a note here IN THE SAME TRANSACTION
-- as the booking change: either both are saved or neither is. A relay then hands the notes
-- to RabbitMQ, and an email worker sends the emails. So an email can't get lost if the app
-- crashes between "booking saved" and "told RabbitMQ".

CREATE TABLE email_outbox (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id   BIGINT      NOT NULL REFERENCES bookings (id),
    kind         VARCHAR(30) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ,  -- handed to RabbitMQ (null = the relay still has to)
    sent_at      TIMESTAMPTZ,  -- the email went out (a repeated message is skipped)

    CONSTRAINT email_outbox_kind_valid CHECK (kind IN ('BOOKING_CONFIRMED', 'BOOKING_CANCELLED')),
    CONSTRAINT email_outbox_one_per_kind UNIQUE (booking_id, kind)  -- never two confirmations
);

-- The relay asks "which notes aren't published yet?" every second: this keeps that cheap
CREATE INDEX idx_email_outbox_unpublished ON email_outbox (id) WHERE published_at IS NULL;
