package com.skyflow.api.health;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class HealthController {

    record HealthResponse(String status, String service) {}

    @GetMapping("/health")
    public HealthResponse health() {
        return new HealthResponse("UP", "skyflow-api");
    }
}