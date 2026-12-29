package com.skyflow.email;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * skyflow.email.* in application.properties.
 *
 * @param enabled false = do everything except really sending (an online demo without its own email domain)
 * @param from    who the emails come from
 * @param siteUrl the website, for the "Manage your booking" link
 */
@ConfigurationProperties("skyflow.email")
public record EmailProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("Skyflow <bookings@skyflow.test>") String from,
        @DefaultValue("http://localhost:5173") String siteUrl) {
}
