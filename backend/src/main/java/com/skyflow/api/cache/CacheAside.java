package com.skyflow.api.cache;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * The "cache-aside" pattern, with Redis:
 *
 *   1. look in Redis
 *   2. HIT  -> answer from Redis, the database isn't touched
 *   3. MISS -> ask the database, save a copy in Redis with a timer (TTL), answer
 *
 * Postgres stays the source of truth: Redis only holds copies that can be thrown away.
 * If Redis is down, every call is simply a miss: slower, but the site keeps working.
 */
@Component
public class CacheAside {

    private static final Logger log = LoggerFactory.getLogger(CacheAside.class);

    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final CacheProperties properties;
    private final MeterRegistry metrics;

    public CacheAside(StringRedisTemplate redis, JsonMapper jsonMapper, CacheProperties properties,
                      MeterRegistry metrics) {
        this.redis = redis;
        // Keep "08:00-05:00" as it is when reading a copy back. (By default Jackson would
        // turn it into "13:00Z": the same moment, but the website would show the wrong local time.)
        this.json = jsonMapper.rebuild().disable(DateTimeFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE).build();
        this.properties = properties;
        this.metrics = metrics;
    }

    public <T> T getOrLoad(String key, TypeReference<T> type, Duration ttl, Supplier<T> loadFromDatabase) {
        if (!properties.enabled()) {
            return loadFromDatabase.get();
        }

        String cached = null;
        try {
            cached = redis.opsForValue().get(key);
        } catch (RuntimeException e) {
            count("error");
            log.warn("Redis unavailable, using the database instead: {}", e.getMessage());
        }
        if (cached != null) {
            count("hit");
            return json.readValue(cached, type);
        }

        count("miss");
        // Errors (unknown airport...) throw here, so they are never cached
        T value = loadFromDatabase.get();
        try {
            redis.opsForValue().set(key, json.writeValueAsString(value), ttl);
        } catch (RuntimeException e) {
            count("error");
            log.warn("Could not save {} in Redis: {}", key, e.getMessage());
        }
        return value;
    }

    /**
     * Delete a cached copy because the data behind it changed. Done AFTER the database
     * transaction commits: deleting earlier would let another request copy the old,
     * not-yet-changed data back into Redis in between.
     */
    public void evictAfterCommit(String key) {
        if (!properties.enabled()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict(key);
                }
            });
        } else {
            evict(key);
        }
    }

    private void evict(String key) {
        try {
            redis.delete(key);
        } catch (RuntimeException e) {
            // Not fatal: the TTL removes the old copy soon anyway (that's what the safety net is for)
            count("error");
            log.warn("Could not delete {} from Redis, it expires by itself: {}", key, e.getMessage());
        }
    }

    private void count(String result) {
        metrics.counter("skyflow.cache.requests", "result", result).increment();
    }
}
