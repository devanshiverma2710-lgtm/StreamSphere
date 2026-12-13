package com.streamsphere.backend.video.application;

import org.springframework.http.HttpStatus;

public class VideoUploadException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public VideoUploadException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
