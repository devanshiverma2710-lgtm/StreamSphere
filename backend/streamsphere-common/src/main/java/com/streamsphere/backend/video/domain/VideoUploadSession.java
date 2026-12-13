package com.streamsphere.backend.video.domain;

import com.streamsphere.backend.channel.domain.Channel;
import com.streamsphere.backend.common.domain.BaseEntity;
import com.streamsphere.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks S3 multipart upload lifecycle metadata for large videos while delegating part
 * storage and ETag authority to S3 {@code ListParts}.
 *
 * <p>PostgreSQL enforces composite foreign-key alignment across {@code user -> channel -> video -> video_asset}
 * and strict fencing invariants via {@code completion_attempt_id} and {@code completion_lease_expires_at}.
 */
@Entity
@Table(name = "video_upload_sessions")
public class VideoUploadSession extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "channel_id", nullable = false, updatable = false)
    private Channel channel;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "video_id", nullable = false, updatable = false)
    private Video video;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "video_asset_id", nullable = false, updatable = false)
    private VideoAsset videoAsset;

    @Size(max = 255)
    @Column(name = "s3_upload_id", length = 255)
    private String s3UploadId;

    @NotBlank
    @Size(max = 100)
    @Column(name = "expected_mime_type", nullable = false, updatable = false, length = 100)
    private String expectedMimeType;

    @Min(1)
    @Column(name = "expected_file_size_bytes", nullable = false, updatable = false)
    private long expectedFileSizeBytes;

    @Min(5_242_880L)
    @Column(name = "part_size_bytes", nullable = false, updatable = false)
    private long partSizeBytes;

    @Min(1)
    @Max(10_000)
    @Column(name = "expected_part_count", nullable = false, updatable = false)
    private int expectedPartCount;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private VideoUploadSessionStatus status = VideoUploadSessionStatus.INITIATING;

    @Column(name = "completion_attempt_id")
    private UUID completionAttemptId;

    @Column(name = "completion_lease_expires_at")
    private Instant completionLeaseExpiresAt;

    @NotNull
    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "aborted_at")
    private Instant abortedAt;

    protected VideoUploadSession() {
    }

    public VideoUploadSession(
            User user,
            Channel channel,
            Video video,
            VideoAsset videoAsset,
            String expectedMimeType,
            long expectedFileSizeBytes,
            long partSizeBytes,
            int expectedPartCount,
            Instant expiresAt
    ) {
        this.user = user;
        this.channel = channel;
        this.video = video;
        this.videoAsset = videoAsset;
        this.expectedMimeType = expectedMimeType != null ? expectedMimeType.trim() : null;
        this.expectedFileSizeBytes = expectedFileSizeBytes;
        this.partSizeBytes = partSizeBytes;
        this.expectedPartCount = expectedPartCount;
        this.expiresAt = expiresAt;
        this.status = VideoUploadSessionStatus.INITIATING;
    }

    public void activate(String s3UploadId) {
        this.s3UploadId = s3UploadId;
        this.status = VideoUploadSessionStatus.ACTIVE;
        clearCompletionFencing();
    }

    public void beginCompletion(UUID attemptId, Instant leaseExpiresAt) {
        this.status = VideoUploadSessionStatus.COMPLETING;
        this.completionAttemptId = attemptId;
        this.completionLeaseExpiresAt = leaseExpiresAt;
    }

    public void revertToActive() {
        this.status = VideoUploadSessionStatus.ACTIVE;
        clearCompletionFencing();
    }

    public void markCompleted(Instant completedAt) {
        this.status = VideoUploadSessionStatus.COMPLETED;
        this.completedAt = completedAt;
        clearCompletionFencing();
    }

    public void markAborting() {
        this.status = VideoUploadSessionStatus.ABORTING;
        clearCompletionFencing();
    }

    public void markAborted(Instant abortedAt) {
        this.status = VideoUploadSessionStatus.ABORTED;
        this.abortedAt = abortedAt;
        clearCompletionFencing();
    }

    public void markExpired() {
        this.status = VideoUploadSessionStatus.EXPIRED;
        clearCompletionFencing();
    }

    public void markFailed() {
        this.status = VideoUploadSessionStatus.FAILED;
        clearCompletionFencing();
    }

    private void clearCompletionFencing() {
        this.completionAttemptId = null;
        this.completionLeaseExpiresAt = null;
    }

    public User getUser() {
        return user;
    }

    public Channel getChannel() {
        return channel;
    }

    public Video getVideo() {
        return video;
    }

    public VideoAsset getVideoAsset() {
        return videoAsset;
    }

    public String getS3UploadId() {
        return s3UploadId;
    }

    public void setS3UploadId(String s3UploadId) {
        this.s3UploadId = s3UploadId;
    }

    public String getExpectedMimeType() {
        return expectedMimeType;
    }

    public long getExpectedFileSizeBytes() {
        return expectedFileSizeBytes;
    }

    public long getPartSizeBytes() {
        return partSizeBytes;
    }

    public int getExpectedPartCount() {
        return expectedPartCount;
    }

    public VideoUploadSessionStatus getStatus() {
        return status;
    }

    public UUID getCompletionAttemptId() {
        return completionAttemptId;
    }

    public Instant getCompletionLeaseExpiresAt() {
        return completionLeaseExpiresAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getAbortedAt() {
        return abortedAt;
    }
}
