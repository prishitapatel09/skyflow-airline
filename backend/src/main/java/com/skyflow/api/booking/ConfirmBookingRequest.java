package com.skyflow.api.booking;

import jakarta.validation.constraints.NotBlank;

/** DTO for POST /api/bookings/{reference}/confirm: proves it's your booking (like cancel). */
public record ConfirmBookingRequest(@NotBlank String lastName) {
}
