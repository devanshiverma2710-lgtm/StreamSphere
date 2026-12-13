package com.streamsphere.backend.video.domain;

import com.streamsphere.backend.channel.domain.Channel;
import com.streamsphere.backend.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Core video metadata entity. Binary media resides in object storage via {@link VideoAsset}.
 *
 * <p>Deletion relies on soft-delete ({@code deletedAt}) and future asynchronous S3 cleanup.
 * When RabbitMQ is introduced, deletion and transcoding events must be persisted via a
 * transactional outbox in the same database transaction as state transitions so PostgreSQL
 * state and broker messages never diverge.
 */
@Entity
@Table(name = "videos")
public class Video extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "channel_id", nullable = false)
    private Channel channel;

    @NotBlank
    @Size(max = 150)
    @Column(name = "title", nullable = false, length = 150)
    private String title;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Size(max = 40)
    @Column(name = "category", length = 40)
    private String category;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 16)
    private VideoVisibility visibility = VideoVisibility.PRIVATE;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 24)
    private VideoProcessingStatus processingStatus = VideoProcessingStatus.PENDING_UPLOAD;

    @Min(0)
    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "is_short", nullable = false)
    private boolean isShort;

    @Min(0)
    @Column(name = "view_count", nullable = false)
    private long viewCount;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Video() {
    }

    public Video(Channel channel, String title) {
        this.channel = channel;
        this.title = title != null ? title.trim() : null;
        this.visibility = VideoVisibility.PRIVATE;
        this.processingStatus = VideoProcessingStatus.PENDING_UPLOAD;
    }

    public Channel getChannel() {
        return channel;
    }

    public void setChannel(Channel channel) {
        this.channel = channel;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title != null ? title.trim() : null;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public VideoVisibility getVisibility() {
        return visibility;
    }

    public void setVisibility(VideoVisibility visibility) {
        this.visibility = visibility;
    }

    public VideoProcessingStatus getProcessingStatus() {
        return processingStatus;
    }

    public void setProcessingStatus(VideoProcessingStatus processingStatus) {
        this.processingStatus = processingStatus;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public void setDurationSeconds(Integer durationSeconds) {
        this.durationSeconds = durationSeconds;
    }

    public boolean isShort() {
        return isShort;
    }

    public void setShort(boolean isShort) {
        this.isShort = isShort;
    }

    public long getViewCount() {
        return viewCount;
    }

    public void setViewCount(long viewCount) {
        this.viewCount = viewCount;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
