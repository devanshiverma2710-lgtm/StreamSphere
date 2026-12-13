package com.streamsphere.backend.video.application;

import com.streamsphere.backend.video.application.MultipartUploadTxService.CompletionClaimResult.ClaimedCompletion;
import com.streamsphere.backend.video.application.MultipartUploadTxService.SessionSnapshot;
import com.streamsphere.backend.video.infrastructure.MultipartUploadProperties;
import com.streamsphere.backend.video.infrastructure.S3StorageProperties;
import com.streamsphere.backend.video.infrastructure.VideoUploadSessionRepository;
import com.streamsphere.backend.video.infrastructure.VideoUploadSessionRepository.SessionVideoTarget;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Periodically reconciles stuck or expired multipart upload sessions in bounded batches
 * using PostgreSQL partial indexes while keeping all S3 network operations outside
 * database transactions.
 */
@Service
public class MultipartUploadReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(MultipartUploadReconciliationService.class);

    private final VideoUploadSessionRepository sessionRepository;
    private final MultipartUploadTxService txService;
    private final MultipartUploadService multipartUploadService;
    private final S3StoragePort s3StoragePort;
    private final S3StorageProperties s3Properties;
    private final MultipartUploadProperties multipartProperties;

    public MultipartUploadReconciliationService(
            VideoUploadSessionRepository sessionRepository,
            MultipartUploadTxService txService,
            MultipartUploadService multipartUploadService,
            S3StoragePort s3StoragePort,
            S3StorageProperties s3Properties,
            MultipartUploadProperties multipartProperties
    ) {
        this.sessionRepository = sessionRepository;
        this.txService = txService;
        this.multipartUploadService = multipartUploadService;
        this.s3StoragePort = s3StoragePort;
        this.s3Properties = s3Properties;
        this.multipartProperties = multipartProperties;
    }

    @Scheduled(fixedDelayString = "${streamsphere.storage.multipart.reconciliation-fixed-delay:PT30S}")
    public void scheduledReconcile() {
        if (!multipartProperties.isReconciliationEnabled() || !s3Properties.isConfigured()) {
            return;
        }
        reconcileStaleSessions();
    }

    public ReconciliationSummary reconcileStaleSessions() {
        return reconcileStaleSessions(Instant.now());
    }

    public ReconciliationSummary reconcileStaleSessions(Instant now) {
        int staleInitiating = reconcileStaleInitiatingSessions(now);
        int expiredActive = reconcileExpiredActiveSessions(now);
        int staleAborting = reconcileStaleAbortingSessions(now);
        int staleCompleting = reconcileStaleCompletingSessions(now);
        return new ReconciliationSummary(staleInitiating, expiredActive, staleAborting, staleCompleting);
    }

    public int reconcileStaleInitiatingSessions(Instant now) {
        Instant cutoff = now.minus(multipartProperties.staleInitiatingThreshold());
        Pageable batch = PageRequest.of(0, multipartProperties.reconciliationBatchSize());
        List<SessionVideoTarget> candidates = sessionRepository.findStaleInitiatingTargets(cutoff, batch);

        int reconciled = 0;
        for (SessionVideoTarget target : candidates) {
            try {
                if (txService.reconcileStaleInitiatingSession(target.getSessionId(), target.getVideoId(), cutoff)) {
                    reconciled++;
                }
            } catch (RuntimeException ex) {
                log.warn("Failed reconciling stale INITIATING sessionId={}", target.getSessionId(), ex);
            }
        }
        return reconciled;
    }

    public int reconcileExpiredActiveSessions(Instant now) {
        if (!s3Properties.isConfigured()) {
            return 0;
        }
        Pageable batch = PageRequest.of(0, multipartProperties.reconciliationBatchSize());
        List<SessionVideoTarget> candidates = sessionRepository.findExpiredActiveTargets(now, batch);

        int reconciled = 0;
        for (SessionVideoTarget target : candidates) {
            try {
                // Step 1-2: Atomically lock and commit durable ACTIVE -> ABORTING before any S3 network call
                SessionSnapshot snapshot = txService.claimExpiredActiveForAbort(
                        target.getSessionId(),
                        target.getVideoId(),
                        now
                );
                if (snapshot == null) {
                    continue;
                }
                // Step 3: Call S3 AbortMultipartUpload outside DB transaction
                if (snapshot.s3UploadId() != null && !snapshot.s3UploadId().isBlank()) {
                    try {
                        s3StoragePort.abortMultipartUpload(new AbortMultipartCommand(
                                snapshot.bucket(),
                                snapshot.key(),
                                snapshot.s3UploadId()
                        ));
                    } catch (StorageException ex) {
                        if (ex.getErrorCode() != StorageException.ErrorCode.UPLOAD_NOT_FOUND) {
                            // Step 5: Transient S3 failure preserves durable ABORTING state for later retry
                            log.warn("S3 abort failed for expired ACTIVE sessionId={}; retaining ABORTING state",
                                    target.getSessionId(), ex);
                            continue;
                        }
                    }
                }
                // Step 4: Mark EXPIRED after S3 confirmed abort or NoSuchUpload
                if (txService.finalizeExpiredAbort(target.getSessionId(), target.getVideoId())) {
                    reconciled++;
                }
            } catch (RuntimeException ex) {
                log.warn("Failed reconciling expired ACTIVE sessionId={}", target.getSessionId(), ex);
            }
        }
        return reconciled;
    }

    public int reconcileStaleAbortingSessions(Instant now) {
        if (!s3Properties.isConfigured()) {
            return 0;
        }
        Instant cutoff = now.minus(multipartProperties.staleAbortingThreshold());
        Pageable batch = PageRequest.of(0, multipartProperties.reconciliationBatchSize());
        List<SessionVideoTarget> candidates = sessionRepository.findStaleAbortingTargets(cutoff, batch);

        int reconciled = 0;
        for (SessionVideoTarget target : candidates) {
            try {
                // Atomically lock and claim ABORTING retry eligibility so concurrent schedulers skip this row
                SessionSnapshot snapshot = txService.claimAbortingForRetry(
                        target.getSessionId(),
                        target.getVideoId(),
                        cutoff,
                        now
                );
                if (snapshot == null) {
                    continue;
                }
                multipartUploadService.executeS3AbortAndFinalize(snapshot);
                reconciled++;
            } catch (RuntimeException ex) {
                log.warn("Retry of stale ABORTING sessionId={} did not finalize yet: {}",
                        target.getSessionId(), ex.getMessage());
            }
        }
        return reconciled;
    }

    public int reconcileStaleCompletingSessions(Instant now) {
        if (!s3Properties.isConfigured()) {
            return 0;
        }
        Pageable batch = PageRequest.of(0, multipartProperties.reconciliationBatchSize());
        List<SessionVideoTarget> candidates = sessionRepository.findStaleCompletingTargets(now, batch);

        int reconciled = 0;
        for (SessionVideoTarget target : candidates) {
            try {
                ClaimedCompletion claim = txService.claimStaleCompletingLease(
                        target.getSessionId(),
                        target.getVideoId(),
                        now
                );
                if (claim == null) {
                    continue;
                }
                multipartUploadService.completeWithClaim(claim.snapshot(), claim.attemptId(), true, null);
                reconciled++;
            } catch (RuntimeException ex) {
                log.warn("Stale COMPLETING recovery did not finalize yet for sessionId={}: {}",
                        target.getSessionId(), ex.getMessage());
            }
        }
        return reconciled;
    }

    public record ReconciliationSummary(
            int staleInitiatingFailed,
            int expiredActiveCleaned,
            int staleAbortingFinalized,
            int staleCompletingProcessed
    ) {
    }
}
