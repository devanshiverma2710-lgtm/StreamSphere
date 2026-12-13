package com.streamsphere.backend.auth.application;

public class GoogleOAuthFlowException extends RuntimeException {

    private final String errorCode;

    public GoogleOAuthFlowException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
