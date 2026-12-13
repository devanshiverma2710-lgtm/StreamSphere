package com.streamsphere.backend.common.api;

import java.time.Instant;

/**
 * Response payload returned by {@link HealthController} for {@code GET /api/v1/health}.
 */
public record HealthResponse(
        String status,
        String service,
        String environment,
        Instant timestamp
) {
}
