package com.streamsphere.backend.video.application;

import java.util.List;

public record ListPartsResult(
        List<ListedUploadPart> parts
) {

    public ListPartsResult {
        parts = parts != null ? List.copyOf(parts) : List.of();
    }
}
