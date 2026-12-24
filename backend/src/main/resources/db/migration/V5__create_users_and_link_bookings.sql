-- V5: user accounts (the "guest book"), and bookings can now belong to an account.

CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         VARCHAR(254) NOT NULL UNIQUE,
    -- Never the password itself: a BCrypt hash like "$2a$10$<22-char salt><31-char hash>" (60 chars)
    password_hash VARCHAR(100) NOT NULL,
    name          VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,

    -- Emails are stored lowercase, so "Ada@x.com" and "ada@x.com" can't be two accounts
    CONSTRAINT users_email_lowercase CHECK (email = lower(email))
);

-- NULL = booked as a guest (no account). Old bookings stay guest bookings.
ALTER TABLE bookings ADD COLUMN user_id BIGINT REFERENCES users (id);

-- "My bookings" looks bookings up by user, so index it
CREATE INDEX idx_bookings_user ON bookings (user_id);
