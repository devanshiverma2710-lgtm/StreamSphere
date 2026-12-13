package com.streamsphere.backend.video.application;

import java.net.URI;
import java.time.Instant;
import java.util.Map;

public record PresignedUploadResult(
        URI uploadUrl,
        Map<String, String> signedHeaders,
        Instant expiresAt
) {

    @Override
    public String toString() {
        // Never expose signed URL query parameters or signatures in logs.
        return "PresignedUploadResult[expiresAt=" + expiresAt
                + ", signedHeaderKeys=" + (signedHeaders != null ? signedHeaders.keySet() : "[]") + "]";
    }
}
