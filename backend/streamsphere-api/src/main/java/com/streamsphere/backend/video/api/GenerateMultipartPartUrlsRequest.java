package com.streamsphere.backend.video.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record GenerateMultipartPartUrlsRequest(
        @NotEmpty(message = "At least one part number is required")
        @Size(max = 50, message = "At most 50 part URLs may be requested at once")
        List<
                @NotNull(message = "Part number must not be null")
                @Min(value = 1, message = "Part number must be at least 1")
                @Max(value = 10_000, message = "Part number must not exceed 10000")
                Integer> partNumbers
) {
}
