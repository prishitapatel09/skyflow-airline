-- V4: bookings (one per purchase) and passengers (one per person on a booking).

CREATE TABLE bookings (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reference       CHAR(6)        NOT NULL UNIQUE,             -- what the customer sees, e.g. K7Q2XM
    flight_id       BIGINT         NOT NULL REFERENCES flights (id),
    status          VARCHAR(20)    NOT NULL,
    contact_email   VARCHAR(254)   NOT NULL,
    passenger_count INT            NOT NULL,
    total_price     NUMERIC(10, 2) NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL,
    cancelled_at    TIMESTAMPTZ,

    CONSTRAINT bookings_status_valid CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    CONSTRAINT bookings_passenger_count_valid CHECK (passenger_count BETWEEN 1 AND 9),
    CONSTRAINT bookings_total_price_not_negative CHECK (total_price >= 0),
    -- a cancelled booking must have a cancel time, a confirmed one must not
    CONSTRAINT bookings_cancelled_at_matches_status
        CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL))
);

CREATE INDEX idx_bookings_flight ON bookings (flight_id);

CREATE TABLE passengers (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id    BIGINT      NOT NULL REFERENCES bookings (id) ON DELETE CASCADE,
    first_name    VARCHAR(60) NOT NULL,
    last_name     VARCHAR(60) NOT NULL,
    date_of_birth DATE        NOT NULL
);

CREATE INDEX idx_passengers_booking ON passengers (booking_id);
