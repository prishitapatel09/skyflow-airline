package com.skyflow.api.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.nio.charset.StandardCharsets;

/**
 * The door guard's rule book: which doors are open to everyone,
 * and which need a valid key card.
 *
 * Deny by default: anything not listed as open needs a login,
 * so a new endpoint is safe even if someone forgets to add a rule.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService) throws Exception {
        http
                .authorizeHttpRequests(doors -> doors
                        // Guests can search, book and manage with reference + last name, like on real airline sites
                        .requestMatchers(HttpMethod.GET, "/api/health", "/api/airports", "/api/flights", "/api/flights/*")
                        .permitAll()
                        .requestMatchers("/api/bookings", "/api/bookings/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login", "/api/auth/logout")
                        .permitAll()
                        // Stripe can't log in: its webhook calls are checked by their signature instead
                        .requestMatchers(HttpMethod.POST, "/api/stripe/webhook").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/*", "/error").permitAll()
                        // Prometheus can't log in. This page only exists where METRICS_PAGES turns it on, never online
                        .requestMatchers(HttpMethod.GET, "/actuator/prometheus").permitAll()
                        // Everything else (/api/auth/me, /api/me/bookings...) needs a key card
                        .anyRequest().authenticated())

                // Read the key card from the cookie on every request
                .addFilterBefore(new JwtCookieFilter(jwtService), UsernamePasswordAuthenticationFilter.class)

                // Stateless: the server remembers nobody between requests. The key card says who you are.
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // CSRF tokens are off: the cookie is SameSite=Strict, so the browser never sends it
                // on requests started by another site, which is the attack CSRF tokens prevent.
                .csrf(AbstractHttpConfigurer::disable)

                // We have our own JSON login, so turn off Spring's built-in login pages and popups
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)

                // No key card on a locked door -> 401 in the same JSON shape as our other errors
                .exceptionHandling(e -> e.authenticationEntryPoint(notLoggedIn()));

        return http.build();
    }

    /** BCrypt with strength 10 (2^10 rounds, about 0.1 s per hash). */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    private static AuthenticationEntryPoint notLoggedIn() {
        return (request, response, exception) -> {
            response.setStatus(401);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("""
                    {"type":"about:blank","title":"Unauthorized","status":401,"detail":"Please log in to continue"}""");
        };
    }
}
