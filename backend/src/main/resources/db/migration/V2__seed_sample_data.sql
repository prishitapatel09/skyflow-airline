-- V2: sample data so we have something to search while developing.
-- Times include the local time zone offset (-05 Eastern, -06 Central, -08 Pacific in January).

INSERT INTO airports (code, name, city, country) VALUES
    ('BOS', 'Logan International Airport',                 'Boston',        'United States'),
    ('JFK', 'John F. Kennedy International Airport',       'New York',      'United States'),
    ('ORD', 'O''Hare International Airport',               'Chicago',       'United States'),
    ('LAX', 'Los Angeles International Airport',           'Los Angeles',   'United States'),
    ('SFO', 'San Francisco International Airport',         'San Francisco', 'United States'),
    ('SEA', 'Seattle-Tacoma International Airport',        'Seattle',       'United States');

-- Look up airport ids by code, so we never hard-code ids like 1, 2, 3
INSERT INTO flights (flight_number, origin_airport_id, destination_airport_id,
                     departure_time, arrival_time, price, total_seats, available_seats)
SELECT v.flight_number, o.id, d.id,
       v.departure_time::timestamptz, v.arrival_time::timestamptz,
       v.price, v.total_seats, v.available_seats
FROM (VALUES
    -- number  from   to     departs (local)          arrives (local)          price   seats left
    ('SF101', 'BOS', 'LAX', '2027-01-10 08:00-05', '2027-01-10 11:35-08', 289.00, 180, 42),
    ('SF103', 'BOS', 'LAX', '2027-01-10 17:30-05', '2027-01-10 21:05-08', 249.00, 180,  3),
    ('SF102', 'LAX', 'BOS', '2027-01-12 13:00-08', '2027-01-12 21:30-05', 299.00, 180, 97),
    ('SF201', 'BOS', 'SFO', '2027-01-10 07:15-05', '2027-01-10 10:55-08', 319.00, 160, 120),
    ('SF301', 'JFK', 'LAX', '2027-01-11 09:00-05', '2027-01-11 12:20-08', 279.00, 200, 150),
    ('SF302', 'JFK', 'ORD', '2027-01-11 06:30-05', '2027-01-11 08:05-06', 159.00, 150, 64),
    ('SF401', 'ORD', 'SEA', '2027-01-13 10:00-06', '2027-01-13 12:40-08', 219.00, 150, 88),
    ('SF402', 'SEA', 'SFO', '2027-01-14 15:00-08', '2027-01-14 17:10-08', 129.00, 120, 15),
    ('SF501', 'SFO', 'JFK', '2027-01-15 22:30-08', '2027-01-16 07:05-05', 339.00, 200, 180),  -- overnight "red-eye"
    ('SF601', 'BOS', 'JFK', '2027-01-10 06:00-05', '2027-01-10 07:20-05',  99.00,  76,  0)   -- sold out
) AS v (flight_number, origin, destination, departure_time, arrival_time, price, total_seats, available_seats)
JOIN airports o ON o.code = v.origin
JOIN airports d ON d.code = v.destination;
