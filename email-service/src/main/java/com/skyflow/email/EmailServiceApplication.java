package com.skyflow.email;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.security.Security;

/**
 * Skyflow's email service (Phase 11): a small program with one job.
 *
 *   RabbitMQ message -> ask the backend for the details (gRPC) -> send the email (SMTP)
 *
 * It has no database. If it's down, bookings still work and the messages wait in RabbitMQ.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class EmailServiceApplication {

    public static void main(String[] args) {
        // Java remembers "no such name" for 10 s and addresses for 30 s. A restarted container
        // must be found again sooner than that. Has to run before the first network call.
        Security.setProperty("networkaddress.cache.negative.ttl", "1");
        Security.setProperty("networkaddress.cache.ttl", "5");
        SpringApplication.run(EmailServiceApplication.class, args);
    }
}
