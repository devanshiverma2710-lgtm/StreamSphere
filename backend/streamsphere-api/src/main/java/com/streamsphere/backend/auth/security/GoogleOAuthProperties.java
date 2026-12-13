package com.streamsphere.backend.auth.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "streamsphere.security.oauth2")
public record GoogleOAuthProperties(
        String stateEncryptionSecret,
        Boolean allowEphemeralDevKey,
        Duration stateTtl,
        String stateCookieName,
        Boolean stateCookieSecure,
        String frontendSuccessUri,
        String frontendErrorUri,
        String frontendLinkSuccessUri,
        GoogleClient google
) {

    public GoogleOAuthProperties {
        if (allowEphemeralDevKey == null) {
            allowEphemeralDevKey = Boolean.FALSE;
        }
        if (stateTtl == null || stateTtl.isNegative() || stateTtl.isZero()) {
            stateTtl = Duration.ofMinutes(5);
        }
        if (stateCookieSecure == null) {
            stateCookieSecure = Boolean.TRUE;
        }
        if (stateCookieName == null || stateCookieName.isBlank()) {
            stateCookieName = "__Host-ss_oauth_state";
        }
        if (stateCookieName.startsWith("__Host-") && !stateCookieSecure) {
            throw new IllegalStateException("__Host- prefixed OAuth state cookies require stateCookieSecure=true");
        }
        if (frontendSuccessUri == null || frontendSuccessUri.isBlank()) {
            frontendSuccessUri = "http://localhost:3000/auth/oauth/callback";
        }
        if (frontendErrorUri == null || frontendErrorUri.isBlank()) {
            frontendErrorUri = "http://localhost:3000/auth/oauth/callback";
        }
        if (frontendLinkSuccessUri == null || frontendLinkSuccessUri.isBlank()) {
            frontendLinkSuccessUri = "http://localhost:3000/profile";
        }
        if (google == null) {
            google = new GoogleClient(null, null, null, null, null, null, null);
        }
    }

    public record GoogleClient(
            String clientId,
            String clientSecret,
            String authorizationUri,
            String tokenUri,
            String userInfoUri,
            String jwkSetUri,
            String issuerUri
    ) {
        public GoogleClient {
            if (authorizationUri == null || authorizationUri.isBlank()) {
                authorizationUri = "https://accounts.google.com/o/oauth2/v2/auth";
            }
            if (tokenUri == null || tokenUri.isBlank()) {
                tokenUri = "https://oauth2.googleapis.com/token";
            }
            if (userInfoUri == null || userInfoUri.isBlank()) {
                userInfoUri = "https://openidconnect.googleapis.com/v1/userinfo";
            }
            if (jwkSetUri == null || jwkSetUri.isBlank()) {
                jwkSetUri = "https://www.googleapis.com/oauth2/v3/certs";
            }
            if (issuerUri == null || issuerUri.isBlank()) {
                issuerUri = "https://accounts.google.com";
            }
        }

        public boolean isConfigured() {
            return clientId != null && !clientId.isBlank()
                    && clientSecret != null && !clientSecret.isBlank();
        }
    }
}
