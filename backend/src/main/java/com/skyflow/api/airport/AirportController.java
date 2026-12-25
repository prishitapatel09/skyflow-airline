package com.skyflow.api.airport;

import com.skyflow.api.cache.CacheAside;
import com.skyflow.api.cache.CacheProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;

import java.util.List;

/**
 * GET /api/airports: the list for the "From" / "To" dropdowns on the website.
 * Every visitor loads it and it almost never changes: a perfect thing to cache (for 1 hour).
 */
@RestController
@RequestMapping("/api/airports")
public class AirportController {

    static final String CACHE_KEY = "skyflow:v1:airports";
    private static final TypeReference<List<AirportResponse>> AIRPORTS = new TypeReference<>() {
    };

    private final AirportRepository airports;
    private final CacheAside cache;
    private final CacheProperties cacheProperties;

    // Constructor injection: Spring passes in the beans it created
    public AirportController(AirportRepository airports, CacheAside cache, CacheProperties cacheProperties) {
        this.airports = airports;
        this.cache = cache;
        this.cacheProperties = cacheProperties;
    }

    @GetMapping
    public List<AirportResponse> list() {
        return cache.getOrLoad(CACHE_KEY, AIRPORTS, cacheProperties.airportsTtl(),
                () -> airports.findAllByOrderByCityAsc().stream().map(AirportResponse::from).toList());
    }
}
