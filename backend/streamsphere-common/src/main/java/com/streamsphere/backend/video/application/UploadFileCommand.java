package com.streamsphere.backend.video.application;

import java.nio.file.Path;

public record UploadFileCommand(
        String bucket,
        String key,
        Path sourceFile,
        String contentType,
        String cacheControl
) {

    public UploadFileCommand(String bucket, String key, Path sourceFile, String contentType) {
        this(bucket, key, sourceFile, contentType, null);
    }
}
