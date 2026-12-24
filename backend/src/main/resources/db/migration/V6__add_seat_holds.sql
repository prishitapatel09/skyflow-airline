-- V6: seat holds. A new booking is first HELD (seats taken, waiting for payment)
-- until hold_expires_at. Then it becomes CONFIRMED (paid) or EXPIRED (seats given back).
--
--   HELD ──pay in time──▶ CONFIRMED ──cancel──▶ CANCELLED
--    │ └────cancel─────────────────────────────▶ CANCELLED
--    └──deadline passed (scheduled job)──▶ EXPIRED

ALTER TABLE bookings ADD COLUMN hold_expires_at TIMESTAMPTZ;

-- Bookings made before holds existed were confirmed straight away: they never had a deadline.
ALTER TABLE bookings DROP CONSTRAINT bookings_status_valid;
ALTER TABLE bookings ADD CONSTRAINT bookings_status_valid
    CHECK (status IN ('HELD', 'CONFIRMED', 'CANCELLED', 'EXPIRED'));

-- A held booking must have a deadline
ALTER TABLE bookings ADD CONSTRAINT bookings_held_has_deadline
    CHECK (status <> 'HELD' OR hold_expires_at IS NOT NULL);

-- The scheduled job asks "which HELD bookings are past their deadline?" every 30 seconds.
-- A partial index only contains HELD rows, so it stays tiny however many bookings there are.
CREATE INDEX idx_bookings_held_deadline ON bookings (hold_expires_at) WHERE status = 'HELD';
