package com.streamsphere.backend.video.application;

import java.util.List;

public record CompleteMultipartCommand(
        String bucket,
        String key,
        String uploadId,
        List<CompletedPartSpec> parts
) {
}
