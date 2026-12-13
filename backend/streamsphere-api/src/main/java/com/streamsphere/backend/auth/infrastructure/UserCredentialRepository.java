package com.streamsphere.backend.auth.infrastructure;

import com.streamsphere.backend.auth.domain.UserCredential;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface UserCredentialRepository extends JpaRepository<UserCredential, UUID> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE user_credentials
            SET failed_login_attempts = failed_login_attempts + 1,
                locked_until = CASE
                    WHEN failed_login_attempts + 1 >= :maxAttempts
                    THEN :lockUntilCandidate
                    ELSE locked_until
                END,
                updated_at = :now
            WHERE user_id = :userId
            """, nativeQuery = true)
    int incrementFailedAttemptsAndLockIfThreshold(
            @Param("userId") UUID userId,
            @Param("maxAttempts") int maxAttempts,
            @Param("lockUntilCandidate") Instant lockUntilCandidate,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE user_credentials
            SET failed_login_attempts = 0,
                locked_until = NULL,
                updated_at = :now
            WHERE user_id = :userId
              AND (failed_login_attempts <> 0 OR locked_until IS NOT NULL)
            """, nativeQuery = true)
    int resetFailedAttempts(
            @Param("userId") UUID userId,
            @Param("now") Instant now
    );
}
