package com.streamsphere.backend.auth.domain;

public enum RevokedReason {
    ROTATED,
    LOGOUT,
    LOGOUT_ALL,
    REUSE_DETECTED,
    ADMIN_REVOKED
}
