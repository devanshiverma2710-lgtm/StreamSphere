package com.streamsphere.backend.auth.application;

public class InvalidRefreshTokenException extends RuntimeException {

    private final boolean clearCookie;

    public InvalidRefreshTokenException(String message, boolean clearCookie) {
        super(message);
        this.clearCookie = clearCookie;
    }

    public boolean isClearCookie() {
        return clearCookie;
    }
}
