package com.skyflow.api;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Shared test setup: a temporary PostgreSQL in Docker, used instead of the real skyflow-db.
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
}
