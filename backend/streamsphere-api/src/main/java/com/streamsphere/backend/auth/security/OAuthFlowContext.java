package com.streamsphere.backend.auth.security;

import java.time.Instant;
import java.util.UUID;

public record OAuthFlowContext(
        FlowType flowType,
        UUID linkUserId,
        String state,
        Instant issuedAt,
        Instant expiresAt
) {

    public enum FlowType {
        LOGIN,
        LINK
    }
}
