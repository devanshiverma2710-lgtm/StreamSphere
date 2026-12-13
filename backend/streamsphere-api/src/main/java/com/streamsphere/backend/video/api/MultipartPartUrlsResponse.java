package com.streamsphere.backend.video.api;

import java.util.List;
import java.util.UUID;

public record MultipartPartUrlsResponse(
        UUID videoId,
        UUID sessionId,
        List<PartUploadUrlDto> parts
) {

    public MultipartPartUrlsResponse {
        parts = parts != null ? List.copyOf(parts) : List.of();
    }
}
