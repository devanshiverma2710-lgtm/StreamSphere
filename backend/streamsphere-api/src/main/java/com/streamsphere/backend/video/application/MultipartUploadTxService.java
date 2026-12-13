package com.streamsphere.backend.video.application;

import com.streamsphere.backend.auth.application.AccountDisabledException;
import com.streamsphere.backend.channel.domain.Channel;
import com.streamsphere.backend.channel.infrastructure.ChannelRepository;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import com.streamsphere.backend.video.api.InitiateMultipartUploadResponse;
import com.streamsphere.backend.video.api.InitiateUploadRequest;
import com.streamsphere.backend.video.api.MultipartUploadAbortResponse;
import com.streamsphere.backend.video.api.MultipartUploadCompleteResponse;
import com.streamsphere.backend.video.domain.Video;
import com.streamsphere.backend.video.domain.VideoAsset;
import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoAssetType;
import com.streamsphere.backend.video.domain.VideoProcessingStatus;
import com.streamsphere.backend.video.domain.VideoUploadSession;
import com.streamsphere.backend.video.domain.VideoUploadSessionStatus;
import com.streamsphere.backend.video.domain.VideoVisibility;
import com.streamsphere.backend.video.infrastructure.MultipartUploadProperties;
import com.streamsphere.backend.video.infrastructure.VideoAssetRepository;
import com.streamsphere.backend.video.infrastructure.VideoRepository;
import com.streamsphere.backend.video.infrastructure.VideoUploadSessionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Executes short, strictly bounded PostgreSQL transactions for multipart upload state transitions.
 * Enforces canonical row-lock ordering (User -> Video -> VideoAsset -> VideoUploadSession) and
 * never performs external S3 network I/O inside a transaction.
 */
@Service
public class MultipartUploadTxService {

    public static final String ORIGINAL_RENDITION_LABEL = VideoUploadTxService.ORIGINAL_RENDITION_LABEL;
    private static final Set<VideoUploadSessionStatus> ACTIVE_QUOTA_STATUSES = EnumSet.of(
            VideoUploadSessionStatus.INITIATING,
            VideoUploadSessionStatus.ACTIVE,
            VideoUploadSessionStatus.COMPLETING
    );

    private final UserRepository userRepository;
    private final ChannelRepository channelRepository;
    private final VideoRepository videoRepository;
    private final VideoAssetRepository videoAssetRepository;
    private final VideoUploadSessionRepository sessionRepository;
    private final S3ObjectKeyGenerator keyGenerator;
    private final MultipartUploadProperties multipartProperties;

    public MultipartUploadTxService(
            UserRepository userRepository,
            ChannelRepository channelRepository,
            VideoRepository videoRepository,
            VideoAssetRepository videoAssetRepository,
            VideoUploadSessionRepository sessionRepository,
            S3ObjectKeyGenerator keyGenerator,
            MultipartUploadProperties multipartProperties
    ) {
        this.userRepository = userRepository;
        this.channelRepository = channelRepository;
        this.videoRepository = videoRepository;
        this.videoAssetRepository = videoAssetRepository;
        this.sessionRepository = sessionRepository;
        this.keyGenerator = keyGenerator;
        this.multipartProperties = multipartProperties;
    }

    @Transactional
    public InitiatingSessionTarget createInitiatingSession(
            UUID authenticatedUserId,
            InitiateUploadRequest request,
            String storageBucket,
            String normalizedMimeType,
            long effectivePartSizeBytes,
            int expectedPartCount
    ) {
        User owner = lockAndVerifyActiveUser(authenticatedUserId);

        Channel channel = channelRepository.findById(request.channelId())
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "CHANNEL_NOT_FOUND",
                        "Target channel was not found"
                ));

        if (!channel.getUser().getId().equals(authenticatedUserId)) {
            throw new VideoUploadException(
                    HttpStatus.FORBIDDEN,
                    "CHANNEL_OWNERSHIP_REQUIRED",
                    "You do not have permission to upload videos to this channel"
            );
        }

        long activeSessionCount = sessionRepository.countByUserIdAndStatusIn(authenticatedUserId, ACTIVE_QUOTA_STATUSES);
        if (activeSessionCount >= multipartProperties.maxActiveSessionsPerUser()) {
            throw new VideoUploadException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "ACTIVE_UPLOAD_SESSION_LIMIT_EXCEEDED",
                    "Maximum active multipart upload session limit of "
                            + multipartProperties.maxActiveSessionsPerUser()
                            + " reached"
            );
        }

        Video video = new Video(channel, request.title());
        video.setDescription(trimToNull(request.description()));
        video.setCategory(trimToNull(request.category()));
        video.setShort(request.isShort());
        video.setVisibility(VideoVisibility.PRIVATE);
        video.setProcessingStatus(VideoProcessingStatus.PENDING_UPLOAD);
        video = videoRepository.saveAndFlush(video);

        String objectKey = keyGenerator.generateOriginalVideoKey(
                channel.getId(),
                video.getId(),
                normalizedMimeType
        );

        VideoAsset asset = new VideoAsset(
                video,
                VideoAssetType.ORIGINAL,
                ORIGINAL_RENDITION_LABEL,
                storageBucket,
                objectKey
        );
        asset.setStatus(VideoAssetStatus.PENDING);
        asset.setMimeType(normalizedMimeType);
        asset.setFileSizeBytes(request.fileSizeBytes());
        asset = videoAssetRepository.saveAndFlush(asset);

        Instant expiresAt = Instant.now().plus(multipartProperties.sessionExpiration());
        VideoUploadSession session = new VideoUploadSession(
                owner,
                channel,
                video,
                asset,
                normalizedMimeType,
                request.fileSizeBytes(),
                effectivePartSizeBytes,
                expectedPartCount,
                expiresAt
        );
        session = sessionRepository.saveAndFlush(session);

        return new InitiatingSessionTarget(
                session.getId(),
                video.getId(),
                asset.getId(),
                channel.getId(),
                storageBucket,
                objectKey,
                normalizedMimeType,
                request.fileSizeBytes(),
                effectivePartSizeBytes,
                expectedPartCount,
                expiresAt
        );
    }

    @Transactional
    public InitiateMultipartUploadResponse activateInitiatingSession(UUID sessionId, UUID videoId, String s3UploadId) {
        Video video = loadVideoForUpdate(videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);
        VideoUploadSession session = lockSession(sessionId);

        if (!session.getVideo().getId().equals(video.getId())
                || !session.getVideoAsset().getId().equals(asset.getId())) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Upload session target mismatch during activation"
            );
        }

        if (session.getStatus() != VideoUploadSessionStatus.INITIATING || session.getS3UploadId() != null) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Upload session is no longer in INITIATING state"
            );
        }

        session.activate(s3UploadId);
        session = sessionRepository.saveAndFlush(session);

        return new InitiateMultipartUploadResponse(
                session.getId(),
                video.getId(),
                asset.getId(),
                video.getChannel().getId(),
                video.getProcessingStatus(),
                asset.getStatus(),
                session.getStatus(),
                session.getPartSizeBytes(),
                session.getExpectedPartCount(),
                session.getExpiresAt()
        );
    }

    @Transactional
    public void markInitiationFailed(UUID sessionId, UUID videoId) {
        Video video = videoRepository.findByIdWithChannelForUpdate(videoId).orElse(null);
        VideoAsset asset = videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
                        videoId,
                        VideoAssetType.ORIGINAL,
                        ORIGINAL_RENDITION_LABEL
                )
                .orElse(null);
        VideoUploadSession session = sessionRepository.findByIdForUpdate(sessionId).orElse(null);
        if (video == null || asset == null || session == null) {
            return;
        }
        if (session.getStatus() == VideoUploadSessionStatus.INITIATING && session.getS3UploadId() == null) {
            Instant now = Instant.now();
            session.markFailed();
            video.setProcessingStatus(VideoProcessingStatus.FAILED);
            if (video.getDeletedAt() == null) {
                video.setDeletedAt(now);
            }
            asset.setStatus(VideoAssetStatus.FAILED);
            if (asset.getDeletedAt() == null) {
                asset.setDeletedAt(now);
            }
            sessionRepository.save(session);
            videoAssetRepository.save(asset);
            videoRepository.save(video);
        }
    }

    @Transactional(readOnly = true)
    public SessionSnapshot loadActiveSessionForPartUrls(UUID authenticatedUserId, UUID videoId) {
        assertActiveUser(authenticatedUserId);

        Video video = loadOwnedVideo(authenticatedUserId, videoId);
        VideoAsset asset = loadOriginalAsset(videoId);
        VideoUploadSession session = loadLatestSession(videoId);

        if (video.getDeletedAt() != null || session.getStatus() != VideoUploadSessionStatus.ACTIVE) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Part URLs can only be generated while multipart upload session is ACTIVE"
            );
        }
        if (!session.getExpiresAt().isAfter(Instant.now())) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "UPLOAD_SESSION_EXPIRED",
                    "Multipart upload session has expired"
            );
        }
        if (session.getS3UploadId() == null || session.getS3UploadId().isBlank()) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Multipart upload session has no active S3 upload ID"
            );
        }

        return toSnapshot(session, video, asset);
    }

    @Transactional(readOnly = true)
    public SessionSnapshot loadSessionForPartListing(UUID authenticatedUserId, UUID videoId) {
        assertActiveUser(authenticatedUserId);

        Video video = loadOwnedVideo(authenticatedUserId, videoId);
        VideoAsset asset = loadOriginalAsset(videoId);
        VideoUploadSession session = loadLatestSession(videoId);

        VideoUploadSessionStatus status = session.getStatus();
        if (video.getDeletedAt() != null
                || (status != VideoUploadSessionStatus.ACTIVE && status != VideoUploadSessionStatus.COMPLETING)) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Uploaded parts can only be listed while multipart upload is ACTIVE or COMPLETING"
            );
        }
        if (status == VideoUploadSessionStatus.ACTIVE && !session.getExpiresAt().isAfter(Instant.now())) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "UPLOAD_SESSION_EXPIRED",
                    "Multipart upload session has expired"
            );
        }
        if (session.getS3UploadId() == null || session.getS3UploadId().isBlank()) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Multipart upload session has no active S3 upload ID"
            );
        }

        return toSnapshot(session, video, asset);
    }

    @Transactional
    public CompletionClaimResult claimCompletion(UUID authenticatedUserId, UUID videoId) {
        assertActiveUser(authenticatedUserId);

        Video video = loadOwnedVideoForUpdate(authenticatedUserId, videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);
        VideoUploadSession session = lockLatestSession(videoId);

        if (session.getStatus() == VideoUploadSessionStatus.COMPLETED
                && video.getDeletedAt() == null
                && isUploadedOrBeyond(video.getProcessingStatus())
                && asset.getStatus() == VideoAssetStatus.READY) {
            return CompletionClaimResult.alreadyCompleted(toCompleteResponse(session, video, asset));
        }

        if (video.getDeletedAt() != null) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Deleted video upload cannot be completed"
            );
        }

        Instant now = Instant.now();
        if (session.getStatus() == VideoUploadSessionStatus.ACTIVE) {
            if (!session.getExpiresAt().isAfter(now)) {
                throw new VideoUploadException(
                        HttpStatus.CONFLICT,
                        "UPLOAD_SESSION_EXPIRED",
                        "Multipart upload session has expired"
                );
            }
            if (session.getS3UploadId() == null || session.getS3UploadId().isBlank()) {
                throw new VideoUploadException(
                        HttpStatus.CONFLICT,
                        "INVALID_UPLOAD_STATE",
                        "Multipart upload session has no S3 upload ID"
                );
            }
            UUID attemptId = UUID.randomUUID();
            Instant leaseExpiresAt = now.plus(multipartProperties.completionLeaseDuration());
            session.beginCompletion(attemptId, leaseExpiresAt);
            session = sessionRepository.saveAndFlush(session);
            return CompletionClaimResult.claimed(toSnapshot(session, video, asset), attemptId, false);
        }

        if (session.getStatus() == VideoUploadSessionStatus.COMPLETING) {
            Instant currentLease = session.getCompletionLeaseExpiresAt();
            if (currentLease != null && currentLease.isAfter(now)) {
                throw new VideoUploadException(
                        HttpStatus.CONFLICT,
                        "COMPLETION_IN_PROGRESS",
                        "Multipart upload completion is already in progress"
                );
            }
            UUID newAttemptId = UUID.randomUUID();
            Instant newLeaseExpiresAt = now.plus(multipartProperties.completionLeaseDuration());
            session.beginCompletion(newAttemptId, newLeaseExpiresAt);
            session = sessionRepository.saveAndFlush(session);
            return CompletionClaimResult.claimed(toSnapshot(session, video, asset), newAttemptId, true);
        }

        throw new VideoUploadException(
                HttpStatus.CONFLICT,
                "INVALID_UPLOAD_STATE",
                "Multipart upload cannot be completed in status " + session.getStatus()
        );
    }

    @Transactional
    public CompletionClaimResult.ClaimedCompletion claimStaleCompletingLease(UUID sessionId, UUID videoId, Instant now) {
        Video video = videoRepository.findByIdWithChannelForUpdate(videoId).orElse(null);
        VideoAsset asset = videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
                        videoId,
                        VideoAssetType.ORIGINAL,
                        ORIGINAL_RENDITION_LABEL
                )
                .orElse(null);
        VideoUploadSession session = sessionRepository.findByIdForUpdate(sessionId).orElse(null);
        if (video == null || asset == null || session == null) {
            return null;
        }
        if (session.getStatus() != VideoUploadSessionStatus.COMPLETING
                || session.getCompletionLeaseExpiresAt() == null
                || session.getCompletionLeaseExpiresAt().isAfter(now)) {
            return null;
        }

        UUID newAttemptId = UUID.randomUUID();
        Instant newLeaseExpiresAt = now.plus(multipartProperties.completionLeaseDuration());
        session.beginCompletion(newAttemptId, newLeaseExpiresAt);
        session = sessionRepository.saveAndFlush(session);
        return new CompletionClaimResult.ClaimedCompletion(toSnapshot(session, video, asset), newAttemptId);
    }

    @Transactional(readOnly = true)
    public void verifyAttemptOwnershipBeforeS3Mutation(UUID sessionId, UUID expectedAttemptId) {
        VideoUploadSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "UPLOAD_SESSION_NOT_FOUND",
                        "Multipart upload session was not found"
                ));
        Instant now = Instant.now();
        if (session.getStatus() != VideoUploadSessionStatus.COMPLETING
                || !expectedAttemptId.equals(session.getCompletionAttemptId())
                || session.getCompletionLeaseExpiresAt() == null
                || !session.getCompletionLeaseExpiresAt().isAfter(now)) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "STALE_COMPLETION_ATTEMPT",
                    "Multipart upload completion attempt lost lease ownership before S3 mutation"
            );
        }
    }

    @Transactional
    public MultipartUploadCompleteResponse finalizeCompletionIfFenced(
            UUID sessionId,
            UUID expectedAttemptId,
            UUID videoId,
            long authoritativeSizeBytes,
            String normalizedContentType
    ) {
        Video video = loadVideoForUpdate(videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);

        Instant now = Instant.now();
        int updated = sessionRepository.completeIfFenced(sessionId, expectedAttemptId, now);
        if (updated == 0) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "STALE_COMPLETION_ATTEMPT",
                    "Multipart upload completion attempt lost lease ownership"
            );
        }

        // Re-fetch managed entities because @Modifying(clearAutomatically = true) cleared the persistence context
        video = loadVideoForUpdate(videoId);
        asset = loadOriginalAssetForUpdate(videoId);

        asset.setFileSizeBytes(authoritativeSizeBytes);
        asset.setMimeType(normalizedContentType);
        asset.setStatus(VideoAssetStatus.READY);
        video.setProcessingStatus(VideoProcessingStatus.UPLOADED);

        videoAssetRepository.saveAndFlush(asset);
        videoRepository.saveAndFlush(video);

        VideoUploadSession completedSession = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "UPLOAD_SESSION_NOT_FOUND",
                        "Multipart upload session was not found"
                ));
        return toCompleteResponse(completedSession, video, asset);
    }

    @Transactional
    public void revertCompletionToActiveIfFenced(UUID sessionId, UUID expectedAttemptId, UUID videoId) {
        loadVideoForUpdate(videoId);
        loadOriginalAssetForUpdate(videoId);

        int updated = sessionRepository.transitionFromCompletingIfFenced(
                sessionId,
                expectedAttemptId,
                VideoUploadSessionStatus.ACTIVE,
                Instant.now()
        );
        if (updated == 0) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "STALE_COMPLETION_ATTEMPT",
                    "Multipart upload completion attempt lost lease ownership"
            );
        }
    }

    @Transactional
    public void failCompletionIfFenced(
            UUID sessionId,
            UUID expectedAttemptId,
            UUID videoId,
            VideoUploadSessionStatus targetSessionStatus,
            VideoAssetStatus targetAssetStatus
    ) {
        if (targetSessionStatus != VideoUploadSessionStatus.FAILED
                && targetSessionStatus != VideoUploadSessionStatus.EXPIRED) {
            throw new IllegalArgumentException("Unsupported terminal status from COMPLETING: " + targetSessionStatus);
        }

        Video video = loadVideoForUpdate(videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);

        Instant now = Instant.now();
        int updated = sessionRepository.transitionFromCompletingIfFenced(
                sessionId,
                expectedAttemptId,
                targetSessionStatus,
                now
        );
        if (updated == 0) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "STALE_COMPLETION_ATTEMPT",
                    "Multipart upload completion attempt lost lease ownership"
            );
        }

        // Re-fetch managed entities because @Modifying(clearAutomatically = true) cleared the persistence context
        video = loadVideoForUpdate(videoId);
        asset = loadOriginalAssetForUpdate(videoId);

        video.setProcessingStatus(VideoProcessingStatus.FAILED);
        if (video.getDeletedAt() == null) {
            video.setDeletedAt(now);
        }
        asset.setStatus(targetAssetStatus);
        if (asset.getDeletedAt() == null) {
            asset.setDeletedAt(now);
        }
        videoAssetRepository.saveAndFlush(asset);
        videoRepository.saveAndFlush(video);
    }

    @Transactional
    public AbortClaimResult beginAbort(UUID authenticatedUserId, UUID videoId) {
        assertActiveUser(authenticatedUserId);

        Video video = loadOwnedVideoForUpdate(authenticatedUserId, videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);
        VideoUploadSession session = lockLatestSession(videoId);

        if (session.getStatus() == VideoUploadSessionStatus.ABORTED) {
            return AbortClaimResult.alreadyAborted(toAbortResponse(session, video, asset));
        }

        if (session.getStatus() == VideoUploadSessionStatus.COMPLETING) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "COMPLETION_IN_PROGRESS",
                    "Multipart upload cannot be aborted while completion is in progress"
            );
        }

        if (session.getStatus() != VideoUploadSessionStatus.ACTIVE
                && session.getStatus() != VideoUploadSessionStatus.ABORTING
                && session.getStatus() != VideoUploadSessionStatus.INITIATING) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Multipart upload cannot be aborted in status " + session.getStatus()
            );
        }

        if (session.getStatus() != VideoUploadSessionStatus.ABORTING) {
            Instant now = Instant.now();
            session.markAborting();
            video.setProcessingStatus(VideoProcessingStatus.FAILED);
            if (video.getDeletedAt() == null) {
                video.setDeletedAt(now);
            }
            asset.setStatus(VideoAssetStatus.PENDING_DELETE);
            if (asset.getDeletedAt() == null) {
                asset.setDeletedAt(now);
            }
            sessionRepository.saveAndFlush(session);
            videoAssetRepository.saveAndFlush(asset);
            videoRepository.saveAndFlush(video);
        }

        return AbortClaimResult.aborting(toSnapshot(session, video, asset));
    }

    @Transactional
    public MultipartUploadAbortResponse finalizeAbort(UUID sessionId, UUID videoId) {
        Video video = loadVideoForUpdate(videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);
        VideoUploadSession session = lockSession(sessionId);

        if (session.getStatus() == VideoUploadSessionStatus.ABORTED) {
            return toAbortResponse(session, video, asset);
        }

        if (session.getStatus() != VideoUploadSessionStatus.ABORTING) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Multipart upload is no longer in ABORTING state"
            );
        }

        Instant now = Instant.now();
        session.markAborted(now);
        video.setProcessingStatus(VideoProcessingStatus.FAILED);
        if (video.getDeletedAt() == null) {
            video.setDeletedAt(now);
        }
        asset.setStatus(VideoAssetStatus.DELETED);
        if (asset.getDeletedAt() == null) {
            asset.setDeletedAt(now);
        }

        sessionRepository.saveAndFlush(session);
        videoAssetRepository.saveAndFlush(asset);
        videoRepository.saveAndFlush(video);

        return toAbortResponse(session, video, asset);
    }

    @Transactional
    public boolean reconcileStaleInitiatingSession(UUID sessionId, UUID videoId, Instant cutoff) {
        Video video = videoRepository.findByIdWithChannelForUpdate(videoId).orElse(null);
        VideoAsset asset = videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
                        videoId,
                        VideoAssetType.ORIGINAL,
                        ORIGINAL_RENDITION_LABEL
                )
                .orElse(null);
        VideoUploadSession session = sessionRepository.findByIdForUpdate(sessionId).orElse(null);
        if (video == null || asset == null || session == null) {
            return false;
        }
        if (session.getStatus() != VideoUploadSessionStatus.INITIATING
                || !session.getCreatedAt().isBefore(cutoff)) {
            return false;
        }

        Instant now = Instant.now();
        session.markFailed();
        video.setProcessingStatus(VideoProcessingStatus.FAILED);
        if (video.getDeletedAt() == null) {
            video.setDeletedAt(now);
        }
        asset.setStatus(VideoAssetStatus.FAILED);
        if (asset.getDeletedAt() == null) {
            asset.setDeletedAt(now);
        }
        sessionRepository.save(session);
        videoAssetRepository.save(asset);
        videoRepository.save(video);
        return true;
    }

    @Transactional
    public SessionSnapshot claimExpiredActiveForAbort(UUID sessionId, UUID videoId, Instant now) {
        Video video = videoRepository.findByIdWithChannelForUpdate(videoId).orElse(null);
        VideoAsset asset = videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
                        videoId,
                        VideoAssetType.ORIGINAL,
                        ORIGINAL_RENDITION_LABEL
                )
                .orElse(null);
        VideoUploadSession session = sessionRepository.findByIdForUpdate(sessionId).orElse(null);
        if (video == null || asset == null || session == null) {
            return null;
        }
        if (session.getStatus() != VideoUploadSessionStatus.ACTIVE || session.getExpiresAt().isAfter(now)) {
            return null;
        }

        Instant timestamp = Instant.now();
        session.markAborting();
        video.setProcessingStatus(VideoProcessingStatus.FAILED);
        if (video.getDeletedAt() == null) {
            video.setDeletedAt(timestamp);
        }
        asset.setStatus(VideoAssetStatus.PENDING_DELETE);
        if (asset.getDeletedAt() == null) {
            asset.setDeletedAt(timestamp);
        }
        session = sessionRepository.saveAndFlush(session);
        videoAssetRepository.saveAndFlush(asset);
        videoRepository.saveAndFlush(video);
        return toSnapshot(session, video, asset);
    }

    @Transactional
    public boolean finalizeExpiredAbort(UUID sessionId, UUID videoId) {
        Video video = videoRepository.findByIdWithChannelForUpdate(videoId).orElse(null);
        VideoAsset asset = videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
                        videoId,
                        VideoAssetType.ORIGINAL,
                        ORIGINAL_RENDITION_LABEL
                )
                .orElse(null);
        VideoUploadSession session = sessionRepository.findByIdForUpdate(sessionId).orElse(null);
        if (video == null || asset == null || session == null) {
            return false;
        }
        if (session.getStatus() != VideoUploadSessionStatus.ABORTING) {
            return false;
        }

        Instant timestamp = Instant.now();
        session.markExpired();
        video.setProcessingStatus(VideoProcessingStatus.FAILED);
        if (video.getDeletedAt() == null) {
            video.setDeletedAt(timestamp);
        }
        asset.setStatus(VideoAssetStatus.DELETED);
        if (asset.getDeletedAt() == null) {
            asset.setDeletedAt(timestamp);
        }
        sessionRepository.saveAndFlush(session);
        videoAssetRepository.saveAndFlush(asset);
        videoRepository.saveAndFlush(video);
        return true;
    }

    @Transactional
    public SessionSnapshot claimAbortingForRetry(UUID sessionId, UUID videoId, Instant cutoff, Instant now) {
        Video video = videoRepository.findByIdWithChannelForUpdate(videoId).orElse(null);
        VideoAsset asset = videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
                        videoId,
                        VideoAssetType.ORIGINAL,
                        ORIGINAL_RENDITION_LABEL
                )
                .orElse(null);
        VideoUploadSession session = sessionRepository.findByIdForUpdate(sessionId).orElse(null);
        if (video == null || asset == null || session == null) {
            return null;
        }
        if (session.getStatus() != VideoUploadSessionStatus.ABORTING || session.getUpdatedAt().isAfter(cutoff)) {
            return null;
        }

        // Advance updatedAt past cutoff so concurrent scheduler instances skip this session until retry settles
        Instant claimedAt = now.isAfter(cutoff) ? now.plusMillis(1) : cutoff.plusMillis(1);
        int claimed = sessionRepository.claimAbortingForRetryIfEligible(sessionId, cutoff, claimedAt);
        if (claimed == 0) {
            return null;
        }

        // Re-fetch managed entities because @Modifying(clearAutomatically = true) cleared the persistence context
        video = videoRepository.findByIdWithChannelForUpdate(videoId).orElse(null);
        asset = videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
                        videoId,
                        VideoAssetType.ORIGINAL,
                        ORIGINAL_RENDITION_LABEL
                )
                .orElse(null);
        session = sessionRepository.findByIdForUpdate(sessionId).orElse(null);
        if (video == null || asset == null || session == null) {
            return null;
        }
        return toSnapshot(session, video, asset);
    }

    private User lockAndVerifyActiveUser(UUID userId) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(AccountDisabledException::new);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountDisabledException();
        }
        return user;
    }

    private void assertActiveUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(AccountDisabledException::new);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountDisabledException();
        }
    }

    private Video loadOwnedVideo(UUID authenticatedUserId, UUID videoId) {
        Video video = videoRepository.findByIdWithChannel(videoId)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "VIDEO_NOT_FOUND",
                        "Video was not found"
                ));
        verifyOwnership(video, authenticatedUserId);
        return video;
    }

    private Video loadOwnedVideoForUpdate(UUID authenticatedUserId, UUID videoId) {
        Video video = loadVideoForUpdate(videoId);
        verifyOwnership(video, authenticatedUserId);
        return video;
    }

    private Video loadVideoForUpdate(UUID videoId) {
        return videoRepository.findByIdWithChannelForUpdate(videoId)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "VIDEO_NOT_FOUND",
                        "Video was not found"
                ));
    }

    private void verifyOwnership(Video video, UUID authenticatedUserId) {
        if (!video.getChannel().getUser().getId().equals(authenticatedUserId)) {
            throw new VideoUploadException(
                    HttpStatus.FORBIDDEN,
                    "VIDEO_OWNERSHIP_REQUIRED",
                    "You do not have permission to modify this video"
            );
        }
    }

    private VideoAsset loadOriginalAsset(UUID videoId) {
        return videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabel(videoId, VideoAssetType.ORIGINAL, ORIGINAL_RENDITION_LABEL)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "ASSET_NOT_FOUND",
                        "Original video asset record was not found"
                ));
    }

    private VideoAsset loadOriginalAssetForUpdate(UUID videoId) {
        return videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
                        videoId,
                        VideoAssetType.ORIGINAL,
                        ORIGINAL_RENDITION_LABEL
                )
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "ASSET_NOT_FOUND",
                        "Original video asset record was not found"
                ));
    }

    private VideoUploadSession lockLatestSession(UUID videoId) {
        List<UUID> sessionIds = sessionRepository.findSessionIdsByVideoIdOrderByCreatedAtDesc(
                videoId,
                PageRequest.of(0, 1)
        );
        if (sessionIds.isEmpty()) {
            throw new VideoUploadException(
                    HttpStatus.NOT_FOUND,
                    "UPLOAD_SESSION_NOT_FOUND",
                    "Multipart upload session was not found for video"
            );
        }
        return lockSession(sessionIds.getFirst());
    }

    private VideoUploadSession loadLatestSession(UUID videoId) {
        return sessionRepository.findTopByVideoIdOrderByCreatedAtDesc(videoId)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "UPLOAD_SESSION_NOT_FOUND",
                        "Multipart upload session was not found for video"
                ));
    }

    private VideoUploadSession lockSession(UUID sessionId) {
        return sessionRepository.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "UPLOAD_SESSION_NOT_FOUND",
                        "Multipart upload session was not found"
                ));
    }

    private static boolean isUploadedOrBeyond(VideoProcessingStatus status) {
        return status == VideoProcessingStatus.UPLOADED
                || status == VideoProcessingStatus.PROCESSING
                || status == VideoProcessingStatus.READY;
    }

    private static SessionSnapshot toSnapshot(VideoUploadSession session, Video video, VideoAsset asset) {
        return new SessionSnapshot(
                session.getId(),
                video.getId(),
                asset.getId(),
                video.getChannel().getId(),
                asset.getStorageBucket(),
                asset.getStorageKey(),
                session.getS3UploadId(),
                session.getExpectedMimeType(),
                session.getExpectedFileSizeBytes(),
                session.getPartSizeBytes(),
                session.getExpectedPartCount(),
                session.getStatus(),
                session.getExpiresAt()
        );
    }

    private static MultipartUploadCompleteResponse toCompleteResponse(
            VideoUploadSession session,
            Video video,
            VideoAsset asset
    ) {
        return new MultipartUploadCompleteResponse(
                session.getId(),
                video.getId(),
                asset.getId(),
                session.getStatus(),
                video.getProcessingStatus(),
                asset.getStatus(),
                asset.getFileSizeBytes(),
                asset.getMimeType()
        );
    }

    private static MultipartUploadAbortResponse toAbortResponse(
            VideoUploadSession session,
            Video video,
            VideoAsset asset
    ) {
        return new MultipartUploadAbortResponse(
                session.getId(),
                video.getId(),
                asset.getId(),
                session.getStatus(),
                video.getProcessingStatus(),
                asset.getStatus()
        );
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record InitiatingSessionTarget(
            UUID sessionId,
            UUID videoId,
            UUID assetId,
            UUID channelId,
            String bucket,
            String key,
            String mimeType,
            long expectedFileSizeBytes,
            long partSizeBytes,
            int expectedPartCount,
            Instant expiresAt
    ) {
    }

    public record SessionSnapshot(
            UUID sessionId,
            UUID videoId,
            UUID assetId,
            UUID channelId,
            String bucket,
            String key,
            String s3UploadId,
            String expectedMimeType,
            long expectedFileSizeBytes,
            long partSizeBytes,
            int expectedPartCount,
            VideoUploadSessionStatus status,
            Instant expiresAt
    ) {
    }

    public record CompletionClaimResult(
            MultipartUploadCompleteResponse alreadyCompletedResponse,
            ClaimedCompletion claimed,
            boolean leaseTakeover
    ) {

        static CompletionClaimResult alreadyCompleted(MultipartUploadCompleteResponse response) {
            return new CompletionClaimResult(response, null, false);
        }

        static CompletionClaimResult claimed(SessionSnapshot snapshot, UUID attemptId, boolean leaseTakeover) {
            return new CompletionClaimResult(null, new ClaimedCompletion(snapshot, attemptId), leaseTakeover);
        }

        public record ClaimedCompletion(
                SessionSnapshot snapshot,
                UUID attemptId
        ) {
        }
    }

    public record AbortClaimResult(
            MultipartUploadAbortResponse alreadyAbortedResponse,
            SessionSnapshot abortingTarget
    ) {

        static AbortClaimResult alreadyAborted(MultipartUploadAbortResponse response) {
            return new AbortClaimResult(response, null);
        }

        static AbortClaimResult aborting(SessionSnapshot target) {
            return new AbortClaimResult(null, target);
        }
    }
}
