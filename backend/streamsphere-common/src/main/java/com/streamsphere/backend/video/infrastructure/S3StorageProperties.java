package com.streamsphere.backend.video.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "streamsphere.storage.s3")
public record S3StorageProperties(
        String bucket,
        String region,
        URI endpointOverride,
        Boolean pathStyleAccessEnabled,
        Duration presignedUrlExpiration,
        Long maxVideoUploadBytes,
        Long maxThumbnailUploadBytes,
        Long multipartThresholdBytes,
        Long multipartPartSizeBytes,
        List<String> allowedVideoMimeTypes,
        List<String> allowedThumbnailMimeTypes,
        Duration connectionTimeout,
        Duration socketTimeout,
        Duration apiCallAttemptTimeout,
        Duration apiCallTimeout
) {

    private static final long MIN_MULTIPART_PART_BYTES = 5L * 1024L * 1024L;

    public S3StorageProperties {
        bucket = bucket != null ? bucket.trim() : null;
        region = (region != null && !region.isBlank()) ? region.trim() : null;
        if (pathStyleAccessEnabled == null) {
            pathStyleAccessEnabled = Boolean.FALSE;
        }
        if (presignedUrlExpiration == null || presignedUrlExpiration.isNegative() || presignedUrlExpiration.isZero()) {
            presignedUrlExpiration = Duration.ofMinutes(10);
        }
        if (maxVideoUploadBytes == null || maxVideoUploadBytes <= 0) {
            maxVideoUploadBytes = 2L * 1024L * 1024L * 1024L; // 2 GiB
        }
        if (maxThumbnailUploadBytes == null || maxThumbnailUploadBytes <= 0) {
            maxThumbnailUploadBytes = 10L * 1024L * 1024L; // 10 MiB
        }
        if (multipartThresholdBytes == null || multipartThresholdBytes <= 0) {
            multipartThresholdBytes = 100L * 1024L * 1024L; // 100 MiB
        }
        if (multipartPartSizeBytes == null || multipartPartSizeBytes < MIN_MULTIPART_PART_BYTES) {
            multipartPartSizeBytes = 10L * 1024L * 1024L; // 10 MiB (S3 min is 5 MiB)
        }
        if (allowedVideoMimeTypes == null || allowedVideoMimeTypes.isEmpty()) {
            allowedVideoMimeTypes = List.of("video/mp4", "video/webm", "video/quicktime");
        } else {
            allowedVideoMimeTypes = List.copyOf(allowedVideoMimeTypes);
        }
        if (allowedThumbnailMimeTypes == null || allowedThumbnailMimeTypes.isEmpty()) {
            allowedThumbnailMimeTypes = List.of("image/jpeg", "image/png", "image/webp");
        } else {
            allowedThumbnailMimeTypes = List.copyOf(allowedThumbnailMimeTypes);
        }
        if (connectionTimeout == null || connectionTimeout.isNegative() || connectionTimeout.isZero()) {
            connectionTimeout = Duration.ofSeconds(5);
        }
        if (socketTimeout == null || socketTimeout.isNegative() || socketTimeout.isZero()) {
            socketTimeout = Duration.ofSeconds(15);
        }
        if (apiCallAttemptTimeout == null || apiCallAttemptTimeout.isNegative() || apiCallAttemptTimeout.isZero()) {
            apiCallAttemptTimeout = Duration.ofSeconds(15);
        }
        if (apiCallTimeout == null || apiCallTimeout.isNegative() || apiCallTimeout.isZero()) {
            apiCallTimeout = Duration.ofSeconds(30);
        }
    }

    public boolean isConfigured() {
        return bucket != null && !bucket.isBlank()
                && region != null && !region.isBlank();
    }
}
