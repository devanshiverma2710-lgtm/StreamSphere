package com.streamsphere.backend.video.application;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Generates deterministic, non-guessable S3 object keys using UUID and monotonic
 * execution-generation identifiers only. Never incorporates user-supplied filenames,
 * titles, channel names, or handles.
 */
public class S3ObjectKeyGenerator {

    private static final Pattern RENDITION_SLUG_PATTERN = Pattern.compile("^[a-z0-9]{1,16}$");

    private final MediaMimeTypeResolver mimeTypeResolver;

    public S3ObjectKeyGenerator(MediaMimeTypeResolver mimeTypeResolver) {
        this.mimeTypeResolver = Objects.requireNonNull(mimeTypeResolver, "mimeTypeResolver must not be null");
    }

    public String generateOriginalVideoKey(UUID channelId, UUID videoId, String mimeType) {
        requireUuid(channelId, "channelId");
        requireUuid(videoId, "videoId");
        String ext = mimeTypeResolver.resolveVideoExtension(mimeType);
        return "channels/" + channelId + "/videos/" + videoId + "/original/source." + ext;
    }

    public String generateThumbnailKey(UUID channelId, UUID videoId, UUID assetId, String mimeType) {
        requireUuid(channelId, "channelId");
        requireUuid(videoId, "videoId");
        requireUuid(assetId, "assetId");
        String ext = mimeTypeResolver.resolveThumbnailExtension(mimeType);
        return "channels/" + channelId + "/videos/" + videoId + "/thumbnails/" + assetId + "." + ext;
    }

    public String generateExecutionHlsPrefix(
            UUID channelId,
            UUID videoId,
            UUID jobId,
            long executionGeneration,
            UUID executionId
    ) {
        return executionRoot(channelId, videoId, "hls", jobId, executionGeneration, executionId);
    }

    public String generateExecutionHlsMasterManifestKey(
            UUID channelId,
            UUID videoId,
            UUID jobId,
            long executionGeneration,
            UUID executionId
    ) {
        return generateExecutionHlsPrefix(channelId, videoId, jobId, executionGeneration, executionId) + "master.m3u8";
    }

    public String generateExecutionHlsVariantPlaylistKey(
            UUID channelId,
            UUID videoId,
            UUID jobId,
            long executionGeneration,
            UUID executionId,
            String renditionLabel
    ) {
        String safeLabel = normalizeRenditionSlug(renditionLabel);
        return generateExecutionHlsPrefix(channelId, videoId, jobId, executionGeneration, executionId)
                + safeLabel + "/playlist.m3u8";
    }

    public String generateExecutionHlsSegmentKey(
            UUID channelId,
            UUID videoId,
            UUID jobId,
            long executionGeneration,
            UUID executionId,
            String renditionLabel,
            int segmentIndex
    ) {
        String safeLabel = normalizeRenditionSlug(renditionLabel);
        if (segmentIndex < 0) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "segmentIndex must be non-negative");
        }
        return generateExecutionHlsPrefix(channelId, videoId, jobId, executionGeneration, executionId)
                + safeLabel + "/" + String.format(Locale.ROOT, "seg_%05d.ts", segmentIndex);
    }

    public String generateExecutionThumbnailPrefix(
            UUID channelId,
            UUID videoId,
            UUID jobId,
            long executionGeneration,
            UUID executionId
    ) {
        return executionRoot(channelId, videoId, "thumbnails", jobId, executionGeneration, executionId);
    }

    public String generateExecutionThumbnailKey(
            UUID channelId,
            UUID videoId,
            UUID jobId,
            long executionGeneration,
            UUID executionId,
            String mimeType
    ) {
        String ext = mimeTypeResolver.resolveThumbnailExtension(mimeType);
        return generateExecutionThumbnailPrefix(channelId, videoId, jobId, executionGeneration, executionId)
                + "default." + ext;
    }

    private static String executionRoot(
            UUID channelId,
            UUID videoId,
            String mediaDirectory,
            UUID jobId,
            long executionGeneration,
            UUID executionId
    ) {
        requireUuid(channelId, "channelId");
        requireUuid(videoId, "videoId");
        requireUuid(jobId, "jobId");
        requireUuid(executionId, "executionId");
        if (executionGeneration < 1) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "executionGeneration must be at least 1"
            );
        }
        return "channels/" + channelId + "/videos/" + videoId + "/" + mediaDirectory
                + "/" + jobId + "/g" + executionGeneration + "-" + executionId + "/";
    }

    private static String normalizeRenditionSlug(String renditionLabel) {
        if (renditionLabel == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "renditionLabel must not be null");
        }
        String normalized = renditionLabel.trim().toLowerCase(Locale.ROOT);
        if (!RENDITION_SLUG_PATTERN.matcher(normalized).matches()) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "Invalid renditionLabel format"
            );
        }
        return normalized;
    }

    private static void requireUuid(UUID id, String fieldName) {
        if (id == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, fieldName + " must not be null");
        }
    }
}
