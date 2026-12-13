package com.streamsphere.backend.video.api;

import com.streamsphere.backend.video.domain.VideoUploadSessionStatus;

import java.util.List;
import java.util.UUID;

public record MultipartPartsResponse(
        UUID videoId,
        UUID sessionId,
        VideoUploadSessionStatus sessionStatus,
        int expectedPartCount,
        long partSizeBytes,
        long expectedFileSizeBytes,
        List<UploadedPartInfoDto> uploadedParts
) {

    public MultipartPartsResponse {
        uploadedParts = uploadedParts != null ? List.copyOf(uploadedParts) : List.of();
    }
}
