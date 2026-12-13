package com.streamsphere.backend.video.api;

import java.net.URI;
import java.time.Instant;
import java.util.Map;

public record PartUploadUrlDto(
        int partNumber,
        long expectedContentLengthBytes,
        URI uploadUrl,
        Map<String, String> requiredHeaders,
        Instant expiresAt
) {

    public PartUploadUrlDto {
        requiredHeaders = requiredHeaders != null ? Map.copyOf(requiredHeaders) : Map.of();
    }
}
