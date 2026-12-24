package com.skyflow.api.auth;

import com.skyflow.api.FixedClockConfiguration;
import com.skyflow.api.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sign up, log in, log out, and the key card (JWT) checks,
 * through the real app and the real (temporary) database.
 */
class AuthApiTest extends IntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired
    private AuthProperties authProperties;

    private ResultActions register(String name, String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s", "email": "%s", "password": "%s"}
                        """.formatted(name, email, password)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }

    private ResultActions me(Cookie cookie) throws Exception {
        return mockMvc.perform(get("/api/auth/me").cookie(cookie));
    }

    private Cookie registerAda() throws Exception {
        return register("Ada Lovelace", "ada@example.com", PASSWORD)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getCookie(AuthCookies.NAME);
    }

    private static Cookie keyCard(String token) {
        return new Cookie(AuthCookies.NAME, token);
    }

    // ---- Sign up -------------------------------------------------------------

    @Test
    void signUpStoresABcryptHashNotThePassword() throws Exception {
        register("Ada Lovelace", "  Ada@Example.COM ", PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Ada Lovelace"))
                .andExpect(jsonPath("$.email").value("ada@example.com"))  // stored lowercase
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());     // never sent out

        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = 'ada@example.com'",
                String.class);
        assertThat(hash)
                .isNotEqualTo(PASSWORD)
                .doesNotContain(PASSWORD)
                .startsWith("$2a$10$") // BCrypt, strength 10
                .hasSize(60);
    }

    @Test
    void twoUsersWithTheSamePasswordGetDifferentHashes() throws Exception {
        register("Ada", "ada@example.com", PASSWORD).andExpect(status().isCreated());
        register("Bob", "bob@example.com", PASSWORD).andExpect(status().isCreated());

        // Different random salt per user, so equal passwords don't look equal in the database
        var hashes = jdbc.queryForList("SELECT password_hash FROM users", String.class);
        assertThat(hashes).hasSize(2).doesNotHaveDuplicates();
    }

    @Test
    void signUpSetsASafeCookie() throws Exception {
        String setCookie = register("Ada", "ada@example.com", PASSWORD)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);

        assertThat(setCookie)
                .startsWith(AuthCookies.NAME + "=ey") // a JWT: base64 of {"...
                .contains("HttpOnly")                 // JavaScript can't read it
                .contains("SameSite=Strict")          // not sent on requests from other sites
                .contains("Path=/")
                .contains("Max-Age=3600");            // gone after 1 hour
    }

    @Test
    void emailCanOnlyHaveOneAccount() throws Exception {
        registerAda();

        register("Someone", "ADA@example.com", "another-password")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("An account with this email already exists"));
    }

    @Test
    void signUpChecksEveryField() throws Exception {
        register("", "not-an-email", "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").value("must be 8 to 72 characters"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class)).isZero();
    }

    // ---- Log in --------------------------------------------------------------

    @Test
    void logInWithTheRightPasswordGivesAWorkingKeyCard() throws Exception {
        registerAda();

        Cookie cookie = login("ADA@example.com", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ada Lovelace"))
                .andReturn().getResponse().getCookie(AuthCookies.NAME);

        me(cookie)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ada@example.com"));
    }

    @Test
    void wrongPasswordAndUnknownEmailLookExactlyTheSame() throws Exception {
        registerAda();

        login("ada@example.com", "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Email or password is incorrect"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        login("nobody@example.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Email or password is incorrect"));
    }

    @Test
    void fiveWrongPasswordsLockTheEmailFor15Minutes() throws Exception {
        registerAda();
        for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
            login("ada@example.com", "guess-" + i).andExpect(status().isUnauthorized());
        }

        // Locked: even the right password is refused now, so guessing is pointless
        login("ada@example.com", PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "900"))
                .andExpect(jsonPath("$.detail").value(containsString("Try again in 15 minute(s)")));

        // Other people can still log in
        register("Bob", "bob@example.com", PASSWORD);
        login("bob@example.com", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void aGoodLoginResetsTheFailureCount() throws Exception {
        registerAda();
        for (int i = 0; i < LoginThrottle.MAX_FAILURES - 1; i++) {
            login("ada@example.com", "typo").andExpect(status().isUnauthorized());
        }
        login("ada@example.com", PASSWORD).andExpect(status().isOk());

        for (int i = 0; i < LoginThrottle.MAX_FAILURES - 1; i++) {
            login("ada@example.com", "typo").andExpect(status().isUnauthorized()); // not 429
        }
    }

    // ---- The key card --------------------------------------------------------

    @Test
    void meWithoutAKeyCardIs401() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/problem+json;charset=UTF-8"))
                .andExpect(jsonPath("$.detail").value("Please log in to continue"));
    }

    @Test
    void aChangedKeyCardIsRejected() throws Exception {
        Cookie ada = registerAda();
        register("Bob", "bob@example.com", PASSWORD);
        long bobId = jdbc.queryForObject("SELECT id FROM users WHERE email = 'bob@example.com'", Long.class);

        // Anyone can READ the payload. Try to change it to say "I'm Bob" and keep Ada's signature.
        String[] parts = ada.getValue().split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        assertThat(payload).contains("\"name\":\"Ada Lovelace\""); // readable: never put secrets in a JWT
        String forged = payload.replaceFirst("\"sub\":\"\\d+\"", "\"sub\":\"" + bobId + "\"");
        String forgedToken = parts[0] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(forged.getBytes(StandardCharsets.UTF_8))
                + "." + parts[2];

        me(keyCard(forgedToken)).andExpect(status().isUnauthorized());
    }

    @Test
    void aKeyCardSignedWithAnotherSecretIsRejected() throws Exception {
        registerAda();
        User ada = userWithId(jdbc.queryForObject("SELECT id FROM users", Long.class));

        var otherServer = new JwtService(
                new AuthProperties("some-other-secret-that-is-at-least-32-bytes", Duration.ofHours(1), false),
                Clock.fixed(FixedClockConfiguration.NOW, ZoneOffset.UTC));

        me(keyCard(otherServer.issue(ada))).andExpect(status().isUnauthorized());
    }

    @Test
    void anExpiredKeyCardIsRejected() throws Exception {
        registerAda();
        User ada = userWithId(jdbc.queryForObject("SELECT id FROM users", Long.class));

        // Made 2 hours ago with the real secret: it expired 1 hour ago
        var twoHoursAgo = new JwtService(authProperties,
                Clock.fixed(FixedClockConfiguration.NOW.minus(Duration.ofHours(2)), ZoneOffset.UTC));

        me(keyCard(twoHoursAgo.issue(ada))).andExpect(status().isUnauthorized());
    }

    @Test
    void aBrokenKeyCardDoesNotStopGuests() throws Exception {
        mockMvc.perform(get("/api/airports").cookie(keyCard("garbage.not.ajwt")))
                .andExpect(status().isOk());
    }

    @Test
    void logOutDeletesTheCookie() throws Exception {
        String setCookie = mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent())
                .andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);

        assertThat(setCookie).startsWith(AuthCookies.NAME + "=;").contains("Max-Age=0");
    }

    private static User userWithId(long id) {
        User user = new User("ada@example.com", "unused", "Ada Lovelace", FixedClockConfiguration.NOW);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
