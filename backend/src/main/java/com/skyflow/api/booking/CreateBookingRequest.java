package com.skyflow.api.booking;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * DTO for POST /api/bookings. The annotations are the validation rules:
 * Spring checks them before our code runs and answers 400 if any fail.
 */
public record CreateBookingRequest(
        @NotNull Long flightId,
        @NotBlank @Email @Size(max = 254) String contactEmail,
        @NotEmpty @Size(max = 9, message = "a booking can have at most 9 passengers")
        List<@Valid PassengerRequest> passengers) {
}
