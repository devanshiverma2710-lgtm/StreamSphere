package com.streamsphere.backend.video.api;

import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoProcessingStatus;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record InitiateUploadResponse(
        UUID videoId,
        UUID assetId,
        UUID channelId,
        VideoProcessingStatus processingStatus,
        VideoAssetStatus assetStatus,
        URI uploadUrl,
        Map<String, String> requiredHeaders,
        Instant expiresAt
) {
}
