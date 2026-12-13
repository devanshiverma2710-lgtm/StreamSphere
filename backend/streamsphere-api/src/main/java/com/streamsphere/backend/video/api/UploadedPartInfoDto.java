package com.streamsphere.backend.video.api;

import java.time.Instant;

public record UploadedPartInfoDto(
        int partNumber,
        long sizeBytes,
        String eTag,
        Instant lastModified
) {
}
