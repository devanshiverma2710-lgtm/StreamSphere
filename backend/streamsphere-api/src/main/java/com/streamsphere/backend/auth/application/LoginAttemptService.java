package com.streamsphere.backend.auth.application;

import com.streamsphere.backend.auth.infrastructure.UserCredentialRepository;
import com.streamsphere.backend.auth.security.AuthSecurityProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Isolates failed-login counter increments and resets in {@code REQUIRES_NEW}
 * transactions using atomic PostgreSQL updates so counters persist even when
 * login throws an authentication failure (401/423) and concurrent attempts never
 * lose increments.
 */
@Service
public class LoginAttemptService {

    private final UserCredentialRepository userCredentialRepository;
    private final AuthSecurityProperties authProperties;

    public LoginAttemptService(
            UserCredentialRepository userCredentialRepository,
            AuthSecurityProperties authProperties
    ) {
        this.userCredentialRepository = userCredentialRepository;
        this.authProperties = authProperties;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailedAttempt(UUID userId) {
        Instant now = Instant.now();
        Instant lockUntilCandidate = now.plus(authProperties.lockoutDuration());
        userCredentialRepository.incrementFailedAttemptsAndLockIfThreshold(
                userId,
                authProperties.maxFailedAttempts(),
                lockUntilCandidate,
                now
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void resetAttempts(UUID userId) {
        userCredentialRepository.resetFailedAttempts(userId, Instant.now());
    }
}
