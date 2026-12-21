-- V1: the first version of Skyflow's database.
-- Flyway runs this file once and records it in flyway_schema_history.
-- Never edit this file after it has run: make a new V3, V4... file instead.

CREATE TABLE airports (
    id      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,  -- auto-numbered 1, 2, 3...
    code    CHAR(3)      NOT NULL UNIQUE,                     -- IATA code, e.g. BOS
    name    VARCHAR(120) NOT NULL,
    city    VARCHAR(80)  NOT NULL,
    country VARCHAR(80)  NOT NULL,

    CONSTRAINT airports_code_uppercase CHECK (code = UPPER(code))
);

CREATE TABLE flights (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    flight_number          VARCHAR(10)   NOT NULL,                       -- e.g. SF101
    origin_airport_id      BIGINT        NOT NULL REFERENCES airports (id),
    destination_airport_id BIGINT        NOT NULL REFERENCES airports (id),
    departure_time         TIMESTAMPTZ   NOT NULL,                       -- with time zone
    arrival_time           TIMESTAMPTZ   NOT NULL,
    price                  NUMERIC(10, 2) NOT NULL,                      -- exact money, never float
    total_seats            INT           NOT NULL,
    available_seats        INT           NOT NULL,

    -- Safety rules the database enforces even if the Java code has a bug
    CONSTRAINT flights_different_airports CHECK (origin_airport_id <> destination_airport_id),
    CONSTRAINT flights_arrival_after_departure CHECK (arrival_time > departure_time),
    CONSTRAINT flights_price_not_negative CHECK (price >= 0),
    CONSTRAINT flights_total_seats_positive CHECK (total_seats > 0),
    CONSTRAINT flights_available_seats_valid CHECK (available_seats BETWEEN 0 AND total_seats),
    CONSTRAINT flights_number_departure_unique UNIQUE (flight_number, departure_time)
);

-- Speeds up flight search: "from BOS to LAX, departing on a date"
CREATE INDEX idx_flights_search
    ON flights (origin_airport_id, destination_airport_id, departure_time);
