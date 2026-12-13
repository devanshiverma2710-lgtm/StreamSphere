package com.streamsphere.backend.video.application;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Validates media MIME types against configured allowlists and maps them to canonical extensions.
 */
public class MediaMimeTypeResolver {

    private static final Map<String, String> MIME_TO_EXTENSION = Map.of(
            "video/mp4", "mp4",
            "video/webm", "webm",
            "video/quicktime", "mov",
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp"
    );

    private final Set<String> allowedVideoMimeTypes;
    private final Set<String> allowedThumbnailMimeTypes;

    public MediaMimeTypeResolver(
            Collection<String> allowedVideoMimeTypes,
            Collection<String> allowedThumbnailMimeTypes
    ) {
        this.allowedVideoMimeTypes = normalizeAndValidateAllowlist(allowedVideoMimeTypes, "video");
        this.allowedThumbnailMimeTypes = normalizeAndValidateAllowlist(allowedThumbnailMimeTypes, "thumbnail");
    }

    public String resolveVideoExtension(String rawMimeType) {
        String normalized = normalizeMimeType(rawMimeType);
        if (normalized == null || !allowedVideoMimeTypes.contains(normalized)) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "Unsupported video MIME type: " + (normalized != null ? normalized : "null")
            );
        }
        return MIME_TO_EXTENSION.get(normalized);
    }

    public String resolveThumbnailExtension(String rawMimeType) {
        String normalized = normalizeMimeType(rawMimeType);
        if (normalized == null || !allowedThumbnailMimeTypes.contains(normalized)) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "Unsupported thumbnail MIME type: " + (normalized != null ? normalized : "null")
            );
        }
        return MIME_TO_EXTENSION.get(normalized);
    }

    public static String normalizeMimeType(String rawMimeType) {
        if (rawMimeType == null || rawMimeType.isBlank()) {
            return null;
        }
        String trimmed = rawMimeType.trim().toLowerCase(Locale.ROOT);
        // Reject parameterized MIME headers such as "video/mp4; charset=utf-8" to enforce exact matches.
        if (trimmed.contains(";")) {
            return null;
        }
        return trimmed;
    }

    private static Set<String> normalizeAndValidateAllowlist(Collection<String> rawTypes, String mediaKind) {
        if (rawTypes == null || rawTypes.isEmpty()) {
            throw new IllegalStateException("Allowed " + mediaKind + " MIME types must not be empty");
        }
        return rawTypes.stream()
                .map(MediaMimeTypeResolver::normalizeMimeType)
                .peek(mime -> {
                    if (mime == null || !MIME_TO_EXTENSION.containsKey(mime)) {
                        throw new IllegalStateException("Configured unsupported " + mediaKind + " MIME type: " + mime);
                    }
                })
                .collect(Collectors.toUnmodifiableSet());
    }
}
