package com.skyflow.api.airport;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * GET /api/airports: the list for the "From" / "To" dropdowns on the website.
 * Simple enough that it talks to the repository directly (no business rules yet).
 */
@RestController
@RequestMapping("/api/airports")
public class AirportController {

    private final AirportRepository airports;

    // Constructor injection: Spring passes in the repository it created
    public AirportController(AirportRepository airports) {
        this.airports = airports;
    }

    @GetMapping
    public List<AirportResponse> list() {
        return airports.findAllByOrderByCityAsc().stream()
                .map(AirportResponse::from)
                .toList();
    }
}
