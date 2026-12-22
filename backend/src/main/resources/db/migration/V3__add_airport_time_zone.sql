-- V3: every airport needs its time zone, so "flights on Jan 10 from Boston"
-- means Jan 10 in Boston, and times can be shown in local time.
--
-- Safe way to add a required column to a table that already has rows:
-- 1) add it as optional, 2) fill it in, 3) make it required.

ALTER TABLE airports ADD COLUMN time_zone VARCHAR(50);

UPDATE airports SET time_zone = CASE code
    WHEN 'BOS' THEN 'America/New_York'
    WHEN 'JFK' THEN 'America/New_York'
    WHEN 'ORD' THEN 'America/Chicago'
    WHEN 'LAX' THEN 'America/Los_Angeles'
    WHEN 'SFO' THEN 'America/Los_Angeles'
    WHEN 'SEA' THEN 'America/Los_Angeles'
END;

ALTER TABLE airports ALTER COLUMN time_zone SET NOT NULL;
