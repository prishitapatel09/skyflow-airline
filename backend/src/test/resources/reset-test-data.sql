-- Runs before EVERY integration test, so each test starts from the same data
-- no matter what earlier tests did (test isolation).
-- Seat counts match V2__seed_sample_data.sql: keep them in sync if V2 changes.

DELETE FROM email_outbox;
DELETE FROM passengers;
DELETE FROM bookings;
DELETE FROM users;
DELETE FROM stripe_events;

UPDATE flights SET available_seats = CASE flight_number
    WHEN 'SF101' THEN 42
    WHEN 'SF103' THEN 3
    WHEN 'SF102' THEN 97
    WHEN 'SF201' THEN 120
    WHEN 'SF301' THEN 150
    WHEN 'SF302' THEN 64
    WHEN 'SF401' THEN 88
    WHEN 'SF402' THEN 15
    WHEN 'SF501' THEN 180
    WHEN 'SF601' THEN 0
    ELSE available_seats -- any other flight: leave it as it is
END;
