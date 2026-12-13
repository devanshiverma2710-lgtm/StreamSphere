package com.streamsphere.backend.video.application;

import java.time.Duration;

public record PresignPutCommand(
        String bucket,
        String key,
        String contentType,
        long contentLengthBytes,
        Duration expiration
) {
}
