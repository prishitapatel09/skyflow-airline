package com.skyflow.api.booking;

import jakarta.validation.constraints.NotBlank;

/** DTO for POST /api/bookings/{reference}/payment: proves it's your booking (like cancel). */
public record StartPaymentRequest(@NotBlank String lastName) {
}
