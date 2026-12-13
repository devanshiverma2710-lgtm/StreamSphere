package com.streamsphere.backend.video.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CompleteMultipartUploadRequest(
        List<@NotNull(message = "Part entry must not be null") @Valid ClientPartETag> parts
) {

    public record ClientPartETag(
            @NotNull(message = "Part number is required")
            @Min(value = 1, message = "Part number must be at least 1")
            @Max(value = 10_000, message = "Part number must not exceed 10000")
            Integer partNumber,

            @NotBlank(message = "Part ETag must not be blank")
            @Size(max = 255, message = "Part ETag must not exceed 255 characters")
            String eTag
    ) {
    }
}
