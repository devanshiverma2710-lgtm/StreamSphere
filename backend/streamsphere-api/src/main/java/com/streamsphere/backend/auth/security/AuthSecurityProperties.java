package com.streamsphere.backend.auth.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "streamsphere.security.auth")
public record AuthSecurityProperties(
        int maxFailedAttempts,
        Duration lockoutDuration
) {
    public AuthSecurityProperties {
        if (maxFailedAttempts <= 0) {
            maxFailedAttempts = 5;
        }
        if (lockoutDuration == null) {
            lockoutDuration = Duration.ofMinutes(15);
        }
    }
}
