package com.streamsphere.backend.video.application;

import java.time.Instant;

public record StoredObjectMetadata(
        String bucket,
        String key,
        Long contentLengthBytes,
        String contentType,
        String eTag,
        Instant lastModified
) {
}
