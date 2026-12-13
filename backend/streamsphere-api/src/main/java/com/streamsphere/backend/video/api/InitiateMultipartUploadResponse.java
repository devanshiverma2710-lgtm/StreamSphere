package com.streamsphere.backend.video.api;

import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoProcessingStatus;
import com.streamsphere.backend.video.domain.VideoUploadSessionStatus;

import java.time.Instant;
import java.util.UUID;

public record InitiateMultipartUploadResponse(
        UUID sessionId,
        UUID videoId,
        UUID assetId,
        UUID channelId,
        VideoProcessingStatus processingStatus,
        VideoAssetStatus assetStatus,
        VideoUploadSessionStatus sessionStatus,
        long partSizeBytes,
        int expectedPartCount,
        Instant expiresAt
) {
}
