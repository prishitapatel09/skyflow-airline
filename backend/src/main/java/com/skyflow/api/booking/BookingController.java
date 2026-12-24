package com.skyflow.api.booking;

import com.skyflow.api.auth.AuthUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * POST /api/bookings                         create a booking   -> 201 Created
 *                                            (saved to your account if you're logged in)
 * GET  /api/bookings/{reference}?lastName=   view a booking
 * POST /api/bookings/{reference}/confirm     pay for a HELD booking -> CONFIRMED (body: {"lastName": "..."})
 * POST /api/bookings/{reference}/cancel      cancel a booking (body: {"lastName": "..."})
 */
@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    public ResponseEntity<BookingResponse> create(@Valid @RequestBody CreateBookingRequest request,
                                                  @AuthenticationPrincipal AuthUser user) {
        // user is null for a guest
        BookingResponse booking = bookingService.create(request, user == null ? null : user.id());
        // 201 Created + a Location header saying where the new booking lives
        return ResponseEntity
                .created(URI.create("/api/bookings/" + booking.reference()))
                .body(booking);
    }

    @GetMapping("/{reference}")
    public BookingResponse find(@PathVariable String reference, @RequestParam String lastName) {
        return bookingService.find(reference, lastName);
    }

    @PostMapping("/{reference}/confirm")
    public BookingResponse confirm(@PathVariable String reference,
                                   @Valid @RequestBody ConfirmBookingRequest request) {
        return bookingService.confirm(reference, request.lastName());
    }

    @PostMapping("/{reference}/cancel")
    public BookingResponse cancel(@PathVariable String reference,
                                  @Valid @RequestBody CancelBookingRequest request) {
        return bookingService.cancel(reference, request.lastName());
    }
}
