package com.skyflow.api.flight;

import com.skyflow.api.airport.Airport;
import com.skyflow.api.airport.AirportRepository;
import com.skyflow.api.common.BadRequestException;
import com.skyflow.api.common.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/**
 * The "chef": business rules for finding flights.
 *
 * search() has no @Transactional on purpose: on a cache hit it must not touch the
 * database at all (a transaction would borrow a database connection for nothing).
 * The repository calls below each run in their own short read-only transaction.
 */
@Service
public class FlightService {

    private final FlightRepository flights;
    private final AirportRepository airports;
    private final FlightSearchCache cache;

    public FlightService(FlightRepository flights, AirportRepository airports, FlightSearchCache cache) {
        this.flights = flights;
        this.airports = airports;
        this.cache = cache;
    }

    public List<FlightResponse> search(String fromCode, String toCode, LocalDate date) {
        String from = normalize(fromCode);
        String to = normalize(toCode);

        if (from.equals(to)) {
            throw new BadRequestException("Origin and destination must be different airports");
        }

        // Redis first; only on a miss does the code below run against Postgres
        return cache.getOrSearch(from, to, date, () -> searchDatabase(from, to, date));
    }

    private List<FlightResponse> searchDatabase(String from, String to, LocalDate date) {
        Airport origin = findAirport(from);
        findAirport(to); // make sure the destination exists too

        // "January 10" means January 10 in the departure city's time zone
        ZoneId zone = origin.zoneId();
        Instant startOfDay = date.atStartOfDay(zone).toInstant();
        Instant startOfNextDay = date.plusDays(1).atStartOfDay(zone).toInstant();

        return flights.search(from, to, startOfDay, startOfNextDay).stream()
                .map(FlightResponse::from)
                .toList();
    }

    /** One flight by id: lets a shared /book/{id} link load its flight on its own. */
    @Transactional(readOnly = true)
    public FlightResponse findById(long id) {
        return flights.findWithAirportsById(id)
                .map(FlightResponse::from)
                .orElseThrow(() -> new NotFoundException("No flight with id " + id));
    }

    private Airport findAirport(String code) {
        return airports.findByCode(code)
                .orElseThrow(() -> new NotFoundException("Unknown airport code: " + code));
    }

    private static String normalize(String code) {
        return code.trim().toUpperCase(Locale.ROOT); // "bos " -> "BOS"
    }
}
