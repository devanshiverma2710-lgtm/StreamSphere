package com.streamsphere.backend.auth.application;

public class AccountDisabledException extends RuntimeException {
    public AccountDisabledException() {
        super("Account is not active");
    }
}
