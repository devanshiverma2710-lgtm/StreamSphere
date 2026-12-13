package com.streamsphere.backend.video.api;

import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoProcessingStatus;
import com.streamsphere.backend.video.domain.VideoUploadSessionStatus;

import java.util.UUID;

public record MultipartUploadCompleteResponse(
        UUID sessionId,
        UUID videoId,
        UUID assetId,
        VideoUploadSessionStatus sessionStatus,
        VideoProcessingStatus processingStatus,
        VideoAssetStatus assetStatus,
        Long fileSizeBytes,
        String mimeType
) {
}
