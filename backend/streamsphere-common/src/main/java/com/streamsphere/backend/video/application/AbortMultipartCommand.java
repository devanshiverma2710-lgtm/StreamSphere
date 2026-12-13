package com.streamsphere.backend.video.application;

public record AbortMultipartCommand(
        String bucket,
        String key,
        String uploadId
) {
}
