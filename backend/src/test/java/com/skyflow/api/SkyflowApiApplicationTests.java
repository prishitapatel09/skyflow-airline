package com.skyflow.api;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Smoke test: can the whole app start? (Spring wiring, Flyway migrations,
 * Hibernate checking the entities against the tables.)
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class) // use the temporary test database
class SkyflowApiApplicationTests {

    @Test
    void contextLoads() {
    }
}
