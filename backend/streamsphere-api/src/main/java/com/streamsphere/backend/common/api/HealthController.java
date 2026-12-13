package com.streamsphere.backend.common.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final Environment environment;
    private final String serviceName;

    public HealthController(
            Environment environment,
            @Value("${spring.application.name:streamsphere-backend}") String serviceName
    ) {
        this.environment = environment;
        this.serviceName = serviceName;
    }

    @GetMapping
    public ResponseEntity<HealthResponse> checkHealth() {
        String[] activeProfiles = environment.getActiveProfiles();
        String activeEnv = activeProfiles.length > 0
                ? String.join(",", activeProfiles)
                : String.join(",", environment.getDefaultProfiles());

        HealthResponse response = new HealthResponse(
                "UP",
                serviceName,
                activeEnv,
                Instant.now()
        );
        return ResponseEntity.ok(response);
    }
}
