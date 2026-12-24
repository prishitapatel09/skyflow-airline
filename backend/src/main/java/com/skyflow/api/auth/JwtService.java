package com.skyflow.api.auth;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Makes and checks the "key cards" (JWTs).
 *
 * A JWT is three base64 parts: header.payload.signature
 *   payload   = {"sub": "42", "name": "Ada", "iat": ..., "exp": ..., "iss": "skyflow"}
 *   signature = HMAC-SHA256(header + payload, our secret key)
 *
 * Anyone can READ the payload (it's only base64), so we put nothing secret in it.
 * Nobody can CHANGE it: a changed payload no longer matches the signature,
 * and only the server knows the key to make a new one.
 */
@Service
public class JwtService {

    private static final String ISSUER = "skyflow";

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final Duration ttl;
    private final Clock clock;

    public JwtService(AuthProperties properties, Clock clock) {
        SecretKey key = new SecretKeySpec(properties.jwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        // Check "expired?" with OUR clock (the same one the rest of the app uses, and tests can freeze)
        JwtTimestampValidator notExpired = new JwtTimestampValidator(Duration.ofSeconds(30));
        notExpired.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(notExpired, new JwtIssuerValidator(ISSUER)));
        this.decoder = decoder;

        this.ttl = properties.tokenTtl();
        this.clock = clock;
    }

    /** A signed key card for this user, valid for the configured time (1 hour by default). */
    public String issue(User user) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .claim("name", user.getName())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** The user on a key card, or empty if it's fake, changed, expired or garbage. */
    public Optional<AuthUser> read(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            return Optional.of(new AuthUser(Long.parseLong(jwt.getSubject()), jwt.getClaimAsString("name")));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public Duration ttl() {
        return ttl;
    }
}
