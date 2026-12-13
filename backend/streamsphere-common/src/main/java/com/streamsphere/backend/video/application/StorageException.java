package com.streamsphere.backend.video.application;

public class StorageException extends RuntimeException {

    private final ErrorCode errorCode;

    public StorageException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public StorageException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public enum ErrorCode {
        NOT_CONFIGURED,
        INVALID_INPUT,
        OBJECT_NOT_FOUND,
        UPLOAD_NOT_FOUND,
        ACCESS_DENIED,
        TIMEOUT,
        SERVICE_ERROR
    }
}
