package com.skyflow.api.cache;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * skyflow.cache.* in application.properties.
 *
 * @param enabled          false = always ask Postgres (used to measure the "before" numbers)
 * @param flightSearchTtl  how long a search answer is kept. Seat counts change, so short.
 *                         It's only a safety net: a booking deletes the answer straight away.
 * @param airportsTtl      the airport list almost never changes, so long
 */
@ConfigurationProperties("skyflow.cache")
public record CacheProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("60s") Duration flightSearchTtl,
        @DefaultValue("1h") Duration airportsTtl) {
}
