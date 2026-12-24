package com.skyflow.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// Skip Spring's default "user" account with a random password: we have our own accounts (auth/)
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan // picks up settings classes like auth/AuthProperties
public class SkyflowApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(SkyflowApiApplication.class, args);
	}

}
