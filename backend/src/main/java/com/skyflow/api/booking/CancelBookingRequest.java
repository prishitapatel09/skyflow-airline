package com.skyflow.api.booking;

import jakarta.validation.constraints.NotBlank;

/** DTO for POST /api/bookings/{reference}/cancel: proves it's your booking. */
public record CancelBookingRequest(@NotBlank String lastName) {
}
