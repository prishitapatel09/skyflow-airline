package com.skyflow.api.booking;

import com.jayway.jsonpath.JsonPath;
import com.skyflow.api.IntegrationTest;
import com.skyflow.api.auth.AuthCookies;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bookings linked to accounts: "My bookings", and nobody can see or cancel
 * someone else's.
 */
class MyBookingsApiTest extends IntegrationTest {

    private Cookie signUp(String name, String email) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "email": "%s", "password": "long-enough-password"}
                                """.formatted(name, email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getCookie(AuthCookies.NAME);
    }

    /** Books 1 passenger on SF101, as whoever the cookie says (or as a guest if null). Returns the reference. */
    private String book(Cookie cookie) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/bookings")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "flightId": %d,
                          "contactEmail": "ada@example.com",
                          "passengers": [{ "firstName": "Ada", "lastName": "Lovelace", "dateOfBirth": "1990-12-10" }]
                        }
                        """.formatted(flightId("SF101")));
        if (cookie != null) {
            request.cookie(cookie);
        }
        String body = mockMvc.perform(request)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.reference");
    }

    private Long ownerOf(String reference) {
        return jdbc.queryForObject("SELECT user_id FROM bookings WHERE reference = ?", Long.class, reference);
    }

    private long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    @Test
    void bookingWhileLoggedInIsSavedToTheAccount() throws Exception {
        Cookie ada = signUp("Ada", "ada@example.com");
        String first = book(ada);
        String second = book(ada);

        assertThat(ownerOf(first)).isEqualTo(userId("ada@example.com"));

        mockMvc.perform(get("/api/me/bookings").cookie(ada))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].reference").value(second)) // newest first
                .andExpect(jsonPath("$[1].reference").value(first))
                .andExpect(jsonPath("$[0].flight.flightNumber").value("SF101"));
    }

    @Test
    void guestBookingsBelongToNobody() throws Exception {
        Cookie ada = signUp("Ada", "ada@example.com");
        String reference = book(null);

        assertThat(ownerOf(reference)).isNull();
        mockMvc.perform(get("/api/me/bookings").cookie(ada))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aBrokenCookieStillBooksAsAGuest() throws Exception {
        String reference = book(new Cookie(AuthCookies.NAME, "expired-or-garbage"));

        assertThat(ownerOf(reference)).isNull();
    }

    @Test
    void myBookingsNeedsALogin() throws Exception {
        mockMvc.perform(get("/api/me/bookings"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/me/bookings/{ref}/cancel", "ABC234"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cancelMyOwnBookingReleasesTheSeat() throws Exception {
        Cookie ada = signUp("Ada", "ada@example.com");
        String reference = book(ada);
        assertThat(seatsLeft("SF101")).isEqualTo(41);

        mockMvc.perform(post("/api/me/bookings/{ref}/cancel", reference.toLowerCase()).cookie(ada))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(seatsLeft("SF101")).isEqualTo(42);
    }

    @Test
    void nobodyCanSeeOrCancelSomeoneElsesBooking() throws Exception {
        Cookie ada = signUp("Ada", "ada@example.com");
        Cookie bob = signUp("Bob", "bob@example.com");
        String adasBooking = book(ada);

        mockMvc.perform(get("/api/me/bookings").cookie(bob))
                .andExpect(jsonPath("$.length()").value(0));

        // Same 404 as a booking that doesn't exist: Bob can't even tell it's there
        mockMvc.perform(post("/api/me/bookings/{ref}/cancel", adasBooking).cookie(bob))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No booking " + adasBooking + " in your account"));
        mockMvc.perform(post("/api/me/bookings/{ref}/cancel", "ZZZZZZ").cookie(bob))
                .andExpect(status().isNotFound());

        assertThat(seatsLeft("SF101")).isEqualTo(41); // Ada's seat is still taken
    }

    @Test
    void cancellingTwiceIs409() throws Exception {
        Cookie ada = signUp("Ada", "ada@example.com");
        String reference = book(ada);
        mockMvc.perform(post("/api/me/bookings/{ref}/cancel", reference).cookie(ada)).andExpect(status().isOk());

        mockMvc.perform(post("/api/me/bookings/{ref}/cancel", reference).cookie(ada))
                .andExpect(status().isConflict());
        assertThat(seatsLeft("SF101")).isEqualTo(42); // released once, not twice
    }
}
