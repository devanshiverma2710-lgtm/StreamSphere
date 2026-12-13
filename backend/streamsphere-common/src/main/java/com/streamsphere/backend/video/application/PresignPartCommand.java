package com.streamsphere.backend.video.application;

import java.time.Duration;

public record PresignPartCommand(
        String bucket,
        String key,
        String uploadId,
        int partNumber,
        long partSizeBytes,
        Duration expiration
) {
}
