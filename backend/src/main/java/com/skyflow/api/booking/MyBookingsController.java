package com.skyflow.api.booking;

import com.skyflow.api.auth.AuthUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Bookings of the logged-in account (the guard makes sure someone is logged in).
 *
 * GET  /api/me/bookings                      my bookings, newest first
 * POST /api/me/bookings/{reference}/cancel   cancel one of MY bookings
 *
 * The user id always comes from the key card, never from the URL or body.
 * So there's no "/api/users/42/bookings" where changing 42 to 43 shows
 * someone else's bookings (that bug is called IDOR).
 */
@RestController
@RequestMapping("/api/me/bookings")
public class MyBookingsController {

    private final BookingService bookingService;

    public MyBookingsController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @GetMapping
    public List<BookingResponse> list(@AuthenticationPrincipal AuthUser user) {
        return bookingService.findAllForUser(user.id());
    }

    @PostMapping("/{reference}/cancel")
    public BookingResponse cancel(@PathVariable String reference, @AuthenticationPrincipal AuthUser user) {
        return bookingService.cancelForUser(reference, user.id());
    }
}
