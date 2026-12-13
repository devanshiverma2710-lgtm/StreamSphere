package com.streamsphere.backend.video.application;

public record CompletedPartSpec(
        int partNumber,
        String eTag
) {
}
