package com.streamsphere.backend.auth.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "streamsphere.security.refresh-token")
public record RefreshTokenProperties(
        String cookieName,
        String cookiePath,
        Boolean cookieSecure,
        String sameSite,
        Duration ttl,
        String csrfCookieName,
        String csrfHeaderName,
        Boolean requireOriginValidation
) {

    public RefreshTokenProperties {
        if (cookieName == null || cookieName.isBlank()) {
            cookieName = "ss_refresh";
        }
        if (cookiePath == null || cookiePath.isBlank()) {
            cookiePath = "/api/v1/auth";
        }
        if (cookieSecure == null) {
            // Fail closed to Secure cookies unless explicitly disabled in dev/test profiles.
            cookieSecure = Boolean.TRUE;
        }
        if (sameSite == null || sameSite.isBlank()) {
            sameSite = "Lax";
        }
        if (ttl == null || ttl.isNegative() || ttl.isZero()) {
            ttl = Duration.ofDays(14);
        }
        if (csrfCookieName == null || csrfCookieName.isBlank()) {
            csrfCookieName = "__Host-ss_csrf";
        }
        if (csrfHeaderName == null || csrfHeaderName.isBlank()) {
            csrfHeaderName = "X-CSRF-TOKEN";
        }
        if (requireOriginValidation == null) {
            requireOriginValidation = Boolean.TRUE;
        }
        if (csrfCookieName.startsWith("__Host-") && !cookieSecure) {
            throw new IllegalStateException("__Host- prefixed CSRF cookies require cookieSecure=true");
        }
    }
}
