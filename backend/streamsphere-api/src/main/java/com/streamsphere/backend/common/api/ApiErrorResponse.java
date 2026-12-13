package com.streamsphere.backend.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
        int status,
        String code,
        String message,
        Instant timestamp,
        Map<String, String> fieldErrors
) {
    public ApiErrorResponse(int status, String code, String message) {
        this(status, code, message, Instant.now(), null);
    }

    public ApiErrorResponse(int status, String code, String message, Map<String, String> fieldErrors) {
        this(status, code, message, Instant.now(), fieldErrors);
    }
}
