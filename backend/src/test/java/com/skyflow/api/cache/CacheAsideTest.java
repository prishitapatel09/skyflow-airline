package com.skyflow.api.cache;

import com.skyflow.api.IntegrationTest;
import com.skyflow.api.RedisDown;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** The cache-aside helper itself: counting database calls, deleting after commit, Redis down. */
class CacheAsideTest extends IntegrationTest {

    private static final TypeReference<String> TEXT = new TypeReference<>() {
    };
    private static final Duration ONE_MINUTE = Duration.ofMinutes(1);

    @Autowired
    private CacheAside cache;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private TransactionTemplate transaction;

    private final AtomicInteger databaseCalls = new AtomicInteger();

    private String fromDatabase() {
        databaseCalls.incrementAndGet();
        return "answer";
    }

    @Test
    void onlyTheFirstCallReachesTheDatabase() {
        for (int i = 0; i < 5; i++) {
            assertThat(cache.getOrLoad("test:key", TEXT, ONE_MINUTE, this::fromDatabase)).isEqualTo("answer");
        }

        assertThat(databaseCalls).hasValue(1); // 1 miss, then 4 hits
    }

    @Test
    void theCopyIsOnlyDeletedOnceTheDatabaseChangeIsCommitted() {
        cache.getOrLoad("test:key", TEXT, ONE_MINUTE, this::fromDatabase);

        transaction.executeWithoutResult(status -> {
            cache.evictAfterCommit("test:key");
            // Not yet: until the commit, other requests still see the OLD data in Postgres,
            // so deleting now would let one of them cache it again
            assertThat(redis.hasKey("test:key")).isTrue();
        });

        assertThat(redis.hasKey("test:key")).isFalse();
    }

    @Test
    void aRolledBackChangeKeepsTheCopy() {
        cache.getOrLoad("test:key", TEXT, ONE_MINUTE, this::fromDatabase);

        transaction.executeWithoutResult(status -> {
            cache.evictAfterCommit("test:key");
            status.setRollbackOnly(); // the change is undone, so the copy is still correct
        });

        assertThat(redis.hasKey("test:key")).isTrue();
    }

    @Test
    void ifRedisIsDownEveryCallJustGoesToTheDatabase() {
        CacheAside withRedisDown = new CacheAside(RedisDown.template(), jsonMapper,
                new CacheProperties(true, ONE_MINUTE, ONE_MINUTE), new SimpleMeterRegistry());

        long start = System.nanoTime();
        for (int i = 0; i < 3; i++) {
            assertThat(withRedisDown.getOrLoad("test:key", TEXT, ONE_MINUTE, this::fromDatabase)).isEqualTo("answer");
        }
        withRedisDown.evictAfterCommit("test:key"); // no exception either

        assertThat(databaseCalls).hasValue(3);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void withTheCacheSwitchedOffRedisIsNeverUsed() {
        CacheAside off = new CacheAside(redis, jsonMapper,
                new CacheProperties(false, ONE_MINUTE, ONE_MINUTE), new SimpleMeterRegistry());

        off.getOrLoad("test:key", TEXT, ONE_MINUTE, this::fromDatabase);
        off.getOrLoad("test:key", TEXT, ONE_MINUTE, this::fromDatabase);

        assertThat(databaseCalls).hasValue(2);
        assertThat(redis.hasKey("test:key")).isFalse();
    }

    @Test
    void hitsAndMissesAreCounted() {
        SimpleMeterRegistry metrics = new SimpleMeterRegistry();
        CacheAside counted = new CacheAside(redis, jsonMapper, new CacheProperties(true, ONE_MINUTE, ONE_MINUTE), metrics);

        for (int i = 0; i < 4; i++) {
            counted.getOrLoad("test:key", TEXT, ONE_MINUTE, this::fromDatabase);
        }

        assertThat(metrics.counter("skyflow.cache.requests", "result", "miss").count()).isEqualTo(1);
        assertThat(metrics.counter("skyflow.cache.requests", "result", "hit").count()).isEqualTo(3);
    }
}
