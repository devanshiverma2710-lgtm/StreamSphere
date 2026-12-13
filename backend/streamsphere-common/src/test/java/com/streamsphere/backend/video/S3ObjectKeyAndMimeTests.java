package com.streamsphere.backend.video;

import com.streamsphere.backend.video.application.MediaMimeTypeResolver;
import com.streamsphere.backend.video.application.S3ObjectKeyGenerator;
import com.streamsphere.backend.video.application.StorageException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class S3ObjectKeyAndMimeTests {

    private final MediaMimeTypeResolver mimeTypeResolver = new MediaMimeTypeResolver(
            List.of("video/mp4", "video/webm", "video/quicktime"),
            List.of("image/jpeg", "image/png", "image/webp")
    );
    private final S3ObjectKeyGenerator keyGenerator = new S3ObjectKeyGenerator(mimeTypeResolver);

    @Test
    void mapsAllowedVideoAndThumbnailMimeTypesCaseInsensitively() {
        assertThat(mimeTypeResolver.resolveVideoExtension("video/mp4")).isEqualTo("mp4");
        assertThat(mimeTypeResolver.resolveVideoExtension(" VIDEO/WEBM ")).isEqualTo("webm");
        assertThat(mimeTypeResolver.resolveVideoExtension("video/quicktime")).isEqualTo("mov");

        assertThat(mimeTypeResolver.resolveThumbnailExtension("image/jpeg")).isEqualTo("jpg");
        assertThat(mimeTypeResolver.resolveThumbnailExtension("IMAGE/PNG")).isEqualTo("png");
        assertThat(mimeTypeResolver.resolveThumbnailExtension("image/webp")).isEqualTo("webp");
    }

    @Test
    void rejectsDisallowedOrParameterizedMimeTypes() {
        assertThatThrownBy(() -> mimeTypeResolver.resolveVideoExtension("video/x-msvideo"))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> mimeTypeResolver.resolveVideoExtension("video/mp4; charset=utf-8"))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> mimeTypeResolver.resolveVideoExtension(null))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> mimeTypeResolver.resolveThumbnailExtension("image/svg+xml"))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);
    }

    @Test
    void generatesUuidIsolatedKeysForOriginalVideosAndThumbnails() {
        UUID channelId = UUID.fromString("01900000-0000-7000-8000-000000000001");
        UUID videoId = UUID.fromString("01900000-0000-7000-8000-000000000002");
        UUID assetId = UUID.fromString("01900000-0000-7000-8000-000000000003");

        String originalKey = keyGenerator.generateOriginalVideoKey(channelId, videoId, "video/mp4");
        assertThat(originalKey).isEqualTo(
                "channels/01900000-0000-7000-8000-000000000001/videos/01900000-0000-7000-8000-000000000002/original/source.mp4"
        );

        String thumbnailKey = keyGenerator.generateThumbnailKey(channelId, videoId, assetId, "image/webp");
        assertThat(thumbnailKey).isEqualTo(
                "channels/01900000-0000-7000-8000-000000000001/videos/01900000-0000-7000-8000-000000000002/thumbnails/01900000-0000-7000-8000-000000000003.webp"
        );

        assertThatThrownBy(() -> keyGenerator.generateOriginalVideoKey(null, videoId, "video/mp4"))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> keyGenerator.generateThumbnailKey(channelId, videoId, null, "image/png"))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);
    }

    @Test
    void generatesExecutionGenerationAwareHlsAndThumbnailKeysAndRejectsUnsafeInputs() {
        UUID channelId = UUID.fromString("01900000-0000-7000-8000-000000000001");
        UUID videoId = UUID.fromString("01900000-0000-7000-8000-000000000002");
        UUID jobId = UUID.fromString("01900000-0000-7000-8000-000000000010");
        UUID exec1 = UUID.fromString("01900000-0000-7000-8000-000000000011");
        UUID exec2 = UUID.fromString("01900000-0000-7000-8000-000000000012");

        String prefix1 = keyGenerator.generateExecutionHlsPrefix(channelId, videoId, jobId, 1L, exec1);
        String prefix2 = keyGenerator.generateExecutionHlsPrefix(channelId, videoId, jobId, 2L, exec2);
        assertThat(prefix1).isNotEqualTo(prefix2);
        assertThat(prefix1).isEqualTo(
                "channels/01900000-0000-7000-8000-000000000001/videos/01900000-0000-7000-8000-000000000002/hls/01900000-0000-7000-8000-000000000010/g1-01900000-0000-7000-8000-000000000011/"
        );

        assertThat(keyGenerator.generateExecutionHlsMasterManifestKey(channelId, videoId, jobId, 2L, exec2))
                .isEqualTo(prefix2 + "master.m3u8");
        assertThat(keyGenerator.generateExecutionHlsVariantPlaylistKey(channelId, videoId, jobId, 2L, exec2, "720p"))
                .isEqualTo(prefix2 + "720p/playlist.m3u8");
        assertThat(keyGenerator.generateExecutionHlsSegmentKey(channelId, videoId, jobId, 2L, exec2, "720p", 7))
                .isEqualTo(prefix2 + "720p/seg_00007.ts");

        assertThat(keyGenerator.generateExecutionThumbnailKey(channelId, videoId, jobId, 2L, exec2, "image/jpeg"))
                .isEqualTo(
                        "channels/01900000-0000-7000-8000-000000000001/videos/01900000-0000-7000-8000-000000000002/thumbnails/01900000-0000-7000-8000-000000000010/g2-01900000-0000-7000-8000-000000000012/default.jpg"
                );

        assertThatThrownBy(() -> keyGenerator.generateExecutionHlsPrefix(channelId, videoId, jobId, 0L, exec1))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> keyGenerator.generateExecutionHlsVariantPlaylistKey(channelId, videoId, jobId, 1L, exec1, "../etc"))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> keyGenerator.generateExecutionHlsSegmentKey(channelId, videoId, jobId, 1L, exec1, "720p", -1))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);
    }
}
