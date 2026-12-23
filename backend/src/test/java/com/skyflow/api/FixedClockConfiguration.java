package com.skyflow.api;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * Freezes "now" for integration tests.
 *
 * Without this, tests would use the real time, and once the sample flights
 * (January 2027) are in the past, every booking test would suddenly fail with
 * "already departed" even though no code changed. Tests that depend on today's
 * date are time bombs.
 *
 * @Primary: when the app asks for a Clock, use this one instead of ClockConfig's.
 */
@TestConfiguration(proxyBeanMethods = false)
public class FixedClockConfiguration {

    public static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

    @Bean
    @Primary
    Clock fixedClock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }
}
