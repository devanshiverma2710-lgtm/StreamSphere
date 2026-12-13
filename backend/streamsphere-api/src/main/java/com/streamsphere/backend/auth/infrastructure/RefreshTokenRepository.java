package com.streamsphere.backend.auth.infrastructure;

import com.streamsphere.backend.auth.domain.RefreshToken;
import com.streamsphere.backend.auth.domain.RevokedReason;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT rt FROM RefreshToken rt WHERE rt.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE RefreshToken rt
            SET rt.revokedAt = :revokedAt, rt.revokedReason = :reason
            WHERE rt.familyId = :familyId
              AND rt.revokedAt IS NULL
            """)
    int revokeActiveTokensInFamily(
            @Param("familyId") UUID familyId,
            @Param("reason") RevokedReason reason,
            @Param("revokedAt") Instant revokedAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE RefreshToken rt
            SET rt.revokedAt = :revokedAt, rt.revokedReason = :reason
            WHERE rt.user.id = :userId
              AND rt.revokedAt IS NULL
            """)
    int revokeAllActiveTokensForUser(
            @Param("userId") UUID userId,
            @Param("reason") RevokedReason reason,
            @Param("revokedAt") Instant revokedAt
    );

    long countByFamilyIdAndRevokedAtIsNull(UUID familyId);

    long countByUserIdAndRevokedAtIsNull(UUID userId);
}
