package com.streamsphere.backend.video.application;

import java.nio.file.Path;

public record DownloadObjectCommand(
        String bucket,
        String key,
        Path destinationFile
) {
}
