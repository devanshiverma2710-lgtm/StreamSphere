package com.streamsphere.backend.auth.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "streamsphere.security.jwt")
public record JwtProperties(
        String issuer,
        String audience,
        Duration accessTokenTtl,
        boolean allowEphemeralDevKey,
        String activeKeyId,
        String activePrivateKeyPem,
        String activePublicKeyPem,
        List<VerificationKey> previousPublicKeys
) {
    public JwtProperties {
        if (issuer == null || issuer.isBlank()) {
            issuer = "streamsphere-api";
        }
        if (audience == null || audience.isBlank()) {
            audience = "streamsphere-web";
        }
        if (accessTokenTtl == null) {
            accessTokenTtl = Duration.ofMinutes(15);
        }
        if (previousPublicKeys == null) {
            previousPublicKeys = List.of();
        }
    }

    public record VerificationKey(String kid, String publicKeyPem) {
    }
}
