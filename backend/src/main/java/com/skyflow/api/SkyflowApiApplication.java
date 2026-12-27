package com.skyflow.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerOAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.security.Security;

@SpringBootApplication(exclude = {
		// Spring's default "user" account with a random password: we have our own accounts (auth/)
		UserDetailsServiceAutoConfiguration.class,
		// OAuth2 logins over gRPC: we don't have those, and half its libraries are missing
		GrpcServerOAuth2ResourceServerAutoConfiguration.class})
@ConfigurationPropertiesScan // picks up settings classes like auth/AuthProperties
@EnableScheduling // runs @Scheduled methods, like booking/HoldExpiryJob
public class SkyflowApiApplication {

	public static void main(String[] args) {
		// Java remembers "no such name" for 10 s and addresses for 30 s. A restarted container
		// must be found again sooner than that. Has to run before the first network call.
		Security.setProperty("networkaddress.cache.negative.ttl", "1");
		Security.setProperty("networkaddress.cache.ttl", "5");
		SpringApplication.run(SkyflowApiApplication.class, args);
	}

}
