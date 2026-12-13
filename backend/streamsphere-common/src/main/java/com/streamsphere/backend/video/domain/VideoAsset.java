package com.streamsphere.backend.video.domain;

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
 * S3-backed media asset metadata associated with a {@link Video} (original uploads,
 * thumbnails, transcoded renditions, and HLS manifests).
 *
 * <p>Uses {@code ON DELETE RESTRICT} in PostgreSQL so database rows cannot be removed
 * while S3 objects remain active; asynchronous S3 cleanup must transition assets through
 * {@link VideoAssetStatus#PENDING_DELETE} to {@link VideoAssetStatus#DELETED} first.
 */
@Entity
@Table(name = "video_assets")
public class VideoAsset extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "video_id", nullable = false)
    private Video video;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "asset_type", nullable = false, length = 32)
    private VideoAssetType assetType;

    @NotBlank
    @Size(max = 32)
    @Column(name = "rendition_label", nullable = false, length = 32)
    private String renditionLabel = "default";

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private VideoAssetStatus status = VideoAssetStatus.PENDING;

    @NotBlank
    @Size(max = 128)
    @Column(name = "storage_bucket", nullable = false, length = 128)
    private String storageBucket;

    @NotBlank
    @Size(max = 512)
    @Column(name = "storage_key", nullable = false, length = 512)
    private String storageKey;

    @Size(max = 100)
    @Column(name = "mime_type", length = 100)
    private String mimeType;

    @Min(0)
    @Column(name = "file_size_bytes")
    private Long fileSizeBytes;

    @Min(1)
    @Column(name = "width")
    private Integer width;

    @Min(1)
    @Column(name = "height")
    private Integer height;

    @Min(1)
    @Column(name = "bitrate_kbps")
    private Integer bitrateKbps;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected VideoAsset() {
    }

    public VideoAsset(
            Video video,
            VideoAssetType assetType,
            String renditionLabel,
            String storageBucket,
            String storageKey
    ) {
        this.video = video;
        this.assetType = assetType;
        this.renditionLabel = renditionLabel != null ? renditionLabel.trim() : "default";
        this.storageBucket = storageBucket;
        this.storageKey = storageKey;
        this.status = VideoAssetStatus.PENDING;
    }

    public Video getVideo() {
        return video;
    }

    public void setVideo(Video video) {
        this.video = video;
    }

    public VideoAssetType getAssetType() {
        return assetType;
    }

    public void setAssetType(VideoAssetType assetType) {
        this.assetType = assetType;
    }

    public String getRenditionLabel() {
        return renditionLabel;
    }

    public void setRenditionLabel(String renditionLabel) {
        this.renditionLabel = renditionLabel != null ? renditionLabel.trim() : "default";
    }

    public VideoAssetStatus getStatus() {
        return status;
    }

    public void setStatus(VideoAssetStatus status) {
        this.status = status;
    }

    public String getStorageBucket() {
        return storageBucket;
    }

    public void setStorageBucket(String storageBucket) {
        this.storageBucket = storageBucket;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getMimeType() {
        return mimeType;
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    public Long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public void setFileSizeBytes(Long fileSizeBytes) {
        this.fileSizeBytes = fileSizeBytes;
    }

    public Integer getWidth() {
        return width;
    }

    public void setWidth(Integer width) {
        this.width = width;
    }

    public Integer getHeight() {
        return height;
    }

    public void setHeight(Integer height) {
        this.height = height;
    }

    public Integer getBitrateKbps() {
        return bitrateKbps;
    }

    public void setBitrateKbps(Integer bitrateKbps) {
        this.bitrateKbps = bitrateKbps;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
