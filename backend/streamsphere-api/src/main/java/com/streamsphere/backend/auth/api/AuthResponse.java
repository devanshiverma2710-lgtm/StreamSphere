package com.streamsphere.backend.auth.api;

public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        AuthUserDto user
) {
}
