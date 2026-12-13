package com.streamsphere.backend.video.api;

import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoProcessingStatus;

import java.util.UUID;

public record UploadCompleteResponse(
        UUID videoId,
        UUID assetId,
        VideoProcessingStatus processingStatus,
        VideoAssetStatus assetStatus,
        Long fileSizeBytes,
        String mimeType
) {
}
