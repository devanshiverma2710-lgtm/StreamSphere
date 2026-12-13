package com.streamsphere.backend.video.infrastructure;

import com.streamsphere.backend.video.domain.VideoUploadSession;
import com.streamsphere.backend.video.domain.VideoUploadSessionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VideoUploadSessionRepository extends JpaRepository<VideoUploadSession, UUID> {

    Optional<VideoUploadSession> findTopByVideoIdOrderByCreatedAtDesc(UUID videoId);

    @Query("""
            SELECT s.id
            FROM VideoUploadSession s
            WHERE s.video.id = :videoId
            ORDER BY s.createdAt DESC
            """)
    List<UUID> findSessionIdsByVideoIdOrderByCreatedAtDesc(@Param("videoId") UUID videoId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM VideoUploadSession s WHERE s.id = :sessionId")
    Optional<VideoUploadSession> findByIdForUpdate(@Param("sessionId") UUID sessionId);

    long countByUserIdAndStatusIn(UUID userId, Collection<VideoUploadSessionStatus> statuses);

    @Query("""
            SELECT s.id AS sessionId, s.video.id AS videoId
            FROM VideoUploadSession s
            WHERE s.status = com.streamsphere.backend.video.domain.VideoUploadSessionStatus.INITIATING
              AND s.createdAt < :cutoff
            ORDER BY s.createdAt ASC
            """)
    List<SessionVideoTarget> findStaleInitiatingTargets(@Param("cutoff") Instant cutoff, Pageable pageable);

    @Query("""
            SELECT s.id AS sessionId, s.video.id AS videoId
            FROM VideoUploadSession s
            WHERE s.status = com.streamsphere.backend.video.domain.VideoUploadSessionStatus.ACTIVE
              AND s.expiresAt <= :now
            ORDER BY s.expiresAt ASC
            """)
    List<SessionVideoTarget> findExpiredActiveTargets(@Param("now") Instant now, Pageable pageable);

    @Query("""
            SELECT s.id AS sessionId, s.video.id AS videoId
            FROM VideoUploadSession s
            WHERE s.status = com.streamsphere.backend.video.domain.VideoUploadSessionStatus.ABORTING
              AND s.updatedAt <= :cutoff
            ORDER BY s.updatedAt ASC
            """)
    List<SessionVideoTarget> findStaleAbortingTargets(@Param("cutoff") Instant cutoff, Pageable pageable);

    @Query("""
            SELECT s.id AS sessionId, s.video.id AS videoId
            FROM VideoUploadSession s
            WHERE s.status = com.streamsphere.backend.video.domain.VideoUploadSessionStatus.COMPLETING
              AND s.completionLeaseExpiresAt <= :now
            ORDER BY s.completionLeaseExpiresAt ASC
            """)
    List<SessionVideoTarget> findStaleCompletingTargets(@Param("now") Instant now, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE VideoUploadSession s
            SET s.status = 'COMPLETED',
                s.completedAt = :completedAt,
                s.completionAttemptId = NULL,
                s.completionLeaseExpiresAt = NULL,
                s.updatedAt = :completedAt
            WHERE s.id = :sessionId
              AND s.status = 'COMPLETING'
              AND s.completionAttemptId = :expectedAttemptId
            """)
    int completeIfFenced(
            @Param("sessionId") UUID sessionId,
            @Param("expectedAttemptId") UUID expectedAttemptId,
            @Param("completedAt") Instant completedAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE VideoUploadSession s
            SET s.status = :targetStatus,
                s.completionAttemptId = NULL,
                s.completionLeaseExpiresAt = NULL,
                s.updatedAt = :now
            WHERE s.id = :sessionId
              AND s.status = 'COMPLETING'
              AND s.completionAttemptId = :expectedAttemptId
            """)
    int transitionFromCompletingIfFenced(
            @Param("sessionId") UUID sessionId,
            @Param("expectedAttemptId") UUID expectedAttemptId,
            @Param("targetStatus") VideoUploadSessionStatus targetStatus,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE VideoUploadSession s
            SET s.updatedAt = :claimedAt
            WHERE s.id = :sessionId
              AND s.status = 'ABORTING'
              AND s.updatedAt <= :cutoff
            """)
    int claimAbortingForRetryIfEligible(
            @Param("sessionId") UUID sessionId,
            @Param("cutoff") Instant cutoff,
            @Param("claimedAt") Instant claimedAt
    );

    interface SessionVideoTarget {
        UUID getSessionId();

        UUID getVideoId();
    }
}
