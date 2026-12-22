package com.sip.backend.controller;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Hidden
@RestController
public class HealthController {
    private final HealthEndpoint health;

    public HealthController(HealthEndpoint health) {
        this.health = health;
    }

    @GetMapping({"/", "/ping"})
    public ResponseEntity<Map<String, String>> liveness() {
        return probe("liveness");
    }

    @GetMapping({"/health", "/healthz", "/api/v1/health"})
    public ResponseEntity<Map<String, String>> readiness() {
        return probe("readiness");
    }

    private ResponseEntity<Map<String, String>> probe(String group) {
        HealthComponent result = health.healthForPath(group);
        Status status = result == null ? Status.UNKNOWN : result.getStatus();
        return ResponseEntity.status(Status.UP.equals(status) ? 200 : 503)
                .body(Map.of("status", status.getCode(), "service", "sip-backend"));
    }
}
