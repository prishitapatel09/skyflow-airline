package com.skyflow.api;

import org.junit.jupiter.api.Test;

/**
 * Smoke test: can the whole app start? (Spring wiring, Flyway migrations,
 * Hibernate checking the entities against the tables.)
 * Extends IntegrationTest so it shares the same app and database as the API tests.
 */
class SkyflowApiApplicationTests extends IntegrationTest {

    @Test
    void contextLoads() {
    }
}
