package com.skyflow.api.common;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * One shared clock for "what time is it now?".
 * Code asks the Clock instead of calling Instant.now() directly,
 * so tests can later swap in a fixed time.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
