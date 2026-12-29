-- add_demo_flights(first_day, last_day): every route between our 6 airports, 3 times a day
-- (30 routes x 3 flights = 90 flights per day), so searching feels like a real site.
-- Returns how many flights it added. DemoFlights.java calls it, so the flights never run out.
--
-- "R__" = a REPEATABLE migration: Flyway runs it after the V1, V2... files, and again only
-- if this file changes. That fits functions well: each run replaces the old version.
--
-- It lives in db/demo, not db/migration: the app loads both folders, but the integration
-- tests load only db/migration, so their exact seat counts (V2) stay predictable.

CREATE OR REPLACE FUNCTION add_demo_flights(first_day DATE, last_day DATE) RETURNS INT
LANGUAGE plpgsql AS $$
DECLARE
    added INT;
BEGIN
    -- Several backends can start at the same moment: one adds the flights, the others wait their turn
    PERFORM pg_advisory_xact_lock(HASHTEXT('add_demo_flights'));

    WITH airport_location (code, lat, lon) AS (
        VALUES ('BOS', 42.36, -71.01), ('JFK', 40.64, -73.78), ('ORD', 41.97, -87.91),
               ('LAX', 33.94, -118.41), ('SFO', 37.62, -122.38), ('SEA', 47.45, -122.31)
    ),
    route AS (
        SELECT o.id AS origin_id, d.id AS destination_id, o.time_zone AS origin_zone,
               ROW_NUMBER() OVER (ORDER BY o.code, d.code) AS route_no,
               -- great-circle distance in km (haversine formula)
               2 * 6371 * ASIN(SQRT(
                   POWER(SIN(RADIANS(ld.lat - lo.lat) / 2), 2)
                   + COS(RADIANS(lo.lat)) * COS(RADIANS(ld.lat)) * POWER(SIN(RADIANS(ld.lon - lo.lon) / 2), 2)
               )) AS km
        FROM airports o
        JOIN airports d ON d.id <> o.id
        JOIN airport_location lo ON lo.code = o.code
        JOIN airport_location ld ON ld.code = d.code
    ),
    slot (slot_no, local_time) AS (
        VALUES (0, TIME '06:45'), (1, TIME '12:15'), (2, TIME '18:30')
    ),
    flight AS (
        SELECT 'SF' || (1000 + r.route_no * 10 + s.slot_no) AS flight_number,
               r.origin_id, r.destination_id,
               -- the local clock time at the origin airport, turned into an exact moment
               (day::date + s.local_time) AT TIME ZONE r.origin_zone AS departs,
               -- 30 min for taxi/take-off + cruising at ~800 km/h
               MAKE_INTERVAL(mins => (30 + r.km / 800 * 60)::int) AS flying,
               r.km, day::date AS day, s.slot_no
        FROM route r
        CROSS JOIN slot s
        CROSS JOIN generate_series(first_day, last_day, INTERVAL '1 day') AS day
    )
    INSERT INTO flights (flight_number, origin_airport_id, destination_airport_id,
                         departure_time, arrival_time, price, total_seats, available_seats)
    SELECT flight_number, origin_id, destination_id,
           departs, departs + flying,
           -- base fare by distance, plus a fixed "random" extra (same every run)
           ROUND((59 + km * 0.06 + ABS(HASHTEXT(flight_number || day)) % 60)::numeric, 0),
           180,
           5 + ABS(HASHTEXT(day || flight_number)) % 170
    FROM flight
    -- Already there? Leave it: people may have booked seats on it
    ON CONFLICT (flight_number, departure_time) DO NOTHING;

    GET DIAGNOSTICS added = ROW_COUNT;
    RETURN added;
END
$$;
