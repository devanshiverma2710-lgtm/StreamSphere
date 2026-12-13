package com.streamsphere.backend.video.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record InitiateUploadRequest(
        @NotNull(message = "Channel ID is required")
        UUID channelId,

        @NotBlank(message = "Title is required")
        @Size(max = 150, message = "Title must not exceed 150 characters")
        String title,

        @Size(max = 5000, message = "Description must not exceed 5000 characters")
        String description,

        @Size(max = 40, message = "Category must not exceed 40 characters")
        String category,

        Boolean isShort,

        @NotBlank(message = "MIME type is required")
        @Size(max = 100, message = "MIME type must not exceed 100 characters")
        String mimeType,

        @NotNull(message = "File size in bytes is required")
        @Positive(message = "File size must be strictly positive")
        Long fileSizeBytes
) {

    public InitiateUploadRequest {
        if (isShort == null) {
            isShort = Boolean.FALSE;
        }
    }
}
