package com.skyflow.api;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/**
 * Shared test setup: a temporary PostgreSQL, Redis and RabbitMQ in Docker, used instead of the real ones.
 *
 * - Same image as docker-compose.yml (postgres:17), so tests match the real database.
 * - Runs on a random free port, so it never clashes with anything on your Mac.
 * - @ServiceConnection tells Spring to connect to THIS database instead of the one
 *   in application.properties. No app code changes.
 * - Flyway runs V1..V4 on it at startup, exactly like in the real app.
 *
 * Any test can use it with @Import(TestcontainersConfiguration.class).
 * Spring caches the test context, so one container is shared by all tests in a run.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:17");
    }

    /** Same image as docker-compose.yml. name = "redis" tells Spring what it is. */
    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redisContainer() {
        return new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);
    }

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbitContainer() {
        return new RabbitMQContainer("rabbitmq:4-management");
    }
}
