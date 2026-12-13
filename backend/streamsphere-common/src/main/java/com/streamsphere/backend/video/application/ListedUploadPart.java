package com.streamsphere.backend.video.application;

import java.time.Instant;

public record ListedUploadPart(
        int partNumber,
        String eTag,
        long sizeBytes,
        Instant lastModified
) {
}
