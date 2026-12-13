package com.streamsphere.backend.video.application;

public record InitiateMultipartCommand(
        String bucket,
        String key,
        String contentType
) {
}
