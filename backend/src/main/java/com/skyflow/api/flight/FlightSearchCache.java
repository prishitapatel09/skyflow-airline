package com.skyflow.api.flight;

import com.skyflow.api.cache.CacheAside;
import com.skyflow.api.cache.CacheProperties;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

/**
 * Cached flight searches. One Redis key per search, e.g.
 *   skyflow:v1:flight-search:BOS:LAX:2027-01-10
 * ("v1": if FlightResponse ever changes shape, bump it so old copies are ignored.)
 */
@Component
public class FlightSearchCache {

    private static final TypeReference<List<FlightResponse>> FLIGHTS = new TypeReference<>() {
    };

    private final CacheAside cache;
    private final CacheProperties properties;

    public FlightSearchCache(CacheAside cache, CacheProperties properties) {
        this.cache = cache;
        this.properties = properties;
    }

    static String key(String from, String to, LocalDate date) {
        return "skyflow:v1:flight-search:" + from + ":" + to + ":" + date;
    }

    List<FlightResponse> getOrSearch(String from, String to, LocalDate date, Supplier<List<FlightResponse>> search) {
        return cache.getOrLoad(key(from, to, date), FLIGHTS, properties.flightSearchTtl(), search);
    }

    /** This flight's seat count changed: drop the cached search it appears in. */
    public void forget(Flight flight) {
        // The search date is the departure date in the ORIGIN airport's time zone (see FlightService)
        LocalDate localDate = flight.getDepartureTime().atZone(flight.getOrigin().zoneId()).toLocalDate();
        cache.evictAfterCommit(key(flight.getOrigin().getCode(), flight.getDestination().getCode(), localDate));
    }
}
