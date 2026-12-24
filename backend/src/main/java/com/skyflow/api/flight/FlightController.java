package com.skyflow.api.flight;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * The "waiter": turns HTTP requests into service calls and results into JSON.
 *
 * GET /api/flights?from=BOS&to=LAX&date=2027-01-10   search
 * GET /api/flights/{id}                              one flight
 */
@RestController
@RequestMapping("/api/flights")
public class FlightController {

    private final FlightService flightService;

    public FlightController(FlightService flightService) {
        this.flightService = flightService;
    }

    @GetMapping
    public List<FlightResponse> search(
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return flightService.search(from, to, date);
    }

    @GetMapping("/{id}")
    public FlightResponse find(@PathVariable long id) {
        return flightService.findById(id);
    }
}
