package com.streamsphere.backend.video.application;

import com.streamsphere.backend.auth.application.AccountDisabledException;
import com.streamsphere.backend.channel.domain.Channel;
import com.streamsphere.backend.channel.infrastructure.ChannelRepository;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import com.streamsphere.backend.video.api.InitiateUploadRequest;
import com.streamsphere.backend.video.api.UploadAbortResponse;
import com.streamsphere.backend.video.api.UploadCompleteResponse;
import com.streamsphere.backend.video.domain.Video;
import com.streamsphere.backend.video.domain.VideoAsset;
import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoAssetType;
import com.streamsphere.backend.video.domain.VideoProcessingStatus;
import com.streamsphere.backend.video.domain.VideoVisibility;
import com.streamsphere.backend.video.infrastructure.VideoAssetRepository;
import com.streamsphere.backend.video.infrastructure.VideoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Handles short, isolated PostgreSQL transactions for video upload state transitions.
 * External S3 network operations must always execute outside this service.
 */
@Service
public class VideoUploadTxService {

    public static final String ORIGINAL_RENDITION_LABEL = "source";

    private final UserRepository userRepository;
    private final ChannelRepository channelRepository;
    private final VideoRepository videoRepository;
    private final VideoAssetRepository videoAssetRepository;
    private final S3ObjectKeyGenerator keyGenerator;

    public VideoUploadTxService(
            UserRepository userRepository,
            ChannelRepository channelRepository,
            VideoRepository videoRepository,
            VideoAssetRepository videoAssetRepository,
            S3ObjectKeyGenerator keyGenerator
    ) {
        this.userRepository = userRepository;
        this.channelRepository = channelRepository;
        this.videoRepository = videoRepository;
        this.videoAssetRepository = videoAssetRepository;
        this.keyGenerator = keyGenerator;
    }

    @Transactional
    public PendingUploadTarget createPendingUpload(
            UUID authenticatedUserId,
            InitiateUploadRequest request,
            String storageBucket,
            String normalizedMimeType
    ) {
        assertActiveUser(authenticatedUserId);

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

        return new PendingUploadTarget(
                video.getId(),
                asset.getId(),
                channel.getId(),
                storageBucket,
                objectKey,
                normalizedMimeType,
                request.fileSizeBytes()
        );
    }

    @Transactional
    public PendingUploadTarget loadPendingAssetForRenewal(UUID authenticatedUserId, UUID videoId) {
        assertActiveUser(authenticatedUserId);

        Video video = loadOwnedVideoForUpdate(authenticatedUserId, videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);

        if (video.getDeletedAt() != null
                || video.getProcessingStatus() != VideoProcessingStatus.PENDING_UPLOAD
                || asset.getStatus() != VideoAssetStatus.PENDING) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Upload URL can only be renewed while upload is pending"
            );
        }

        return new PendingUploadTarget(
                video.getId(),
                asset.getId(),
                video.getChannel().getId(),
                asset.getStorageBucket(),
                asset.getStorageKey(),
                asset.getMimeType(),
                asset.getFileSizeBytes()
        );
    }

    @Transactional(readOnly = true)
    public CompletionPreparation prepareCompletion(UUID authenticatedUserId, UUID videoId) {
        assertActiveUser(authenticatedUserId);

        Video video = videoRepository.findByIdWithChannel(videoId)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "VIDEO_NOT_FOUND",
                        "Video was not found"
                ));

        if (!video.getChannel().getUser().getId().equals(authenticatedUserId)) {
            throw new VideoUploadException(
                    HttpStatus.FORBIDDEN,
                    "VIDEO_OWNERSHIP_REQUIRED",
                    "You do not have permission to modify this video"
            );
        }

        VideoAsset asset = videoAssetRepository
                .findByVideoIdAndAssetTypeAndRenditionLabel(videoId, VideoAssetType.ORIGINAL, ORIGINAL_RENDITION_LABEL)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "ASSET_NOT_FOUND",
                        "Original video asset record was not found"
                ));

        if (video.getDeletedAt() == null
                && isUploadedOrBeyond(video.getProcessingStatus())
                && asset.getStatus() == VideoAssetStatus.READY) {
            return CompletionPreparation.alreadyCompleted(toCompleteResponse(video, asset));
        }

        if (video.getDeletedAt() != null
                || video.getProcessingStatus() != VideoProcessingStatus.PENDING_UPLOAD
                || asset.getStatus() != VideoAssetStatus.PENDING) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Upload cannot be completed in its current state"
            );
        }

        return CompletionPreparation.pendingVerification(new PendingUploadTarget(
                video.getId(),
                asset.getId(),
                video.getChannel().getId(),
                asset.getStorageBucket(),
                asset.getStorageKey(),
                asset.getMimeType(),
                asset.getFileSizeBytes()
        ));
    }

    @Transactional
    public UploadCompleteResponse finalizeCompletion(
            UUID authenticatedUserId,
            UUID videoId,
            long authoritativeSizeBytes,
            String normalizedContentType
    ) {
        assertActiveUser(authenticatedUserId);

        Video video = loadOwnedVideoForUpdate(authenticatedUserId, videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);

        if (video.getDeletedAt() == null
                && isUploadedOrBeyond(video.getProcessingStatus())
                && asset.getStatus() == VideoAssetStatus.READY) {
            return toCompleteResponse(video, asset);
        }

        if (video.getDeletedAt() != null
                || video.getProcessingStatus() != VideoProcessingStatus.PENDING_UPLOAD
                || asset.getStatus() != VideoAssetStatus.PENDING) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Upload is no longer pending and cannot be completed"
            );
        }

        asset.setFileSizeBytes(authoritativeSizeBytes);
        asset.setMimeType(normalizedContentType);
        asset.setStatus(VideoAssetStatus.READY);
        video.setProcessingStatus(VideoProcessingStatus.UPLOADED);

        videoAssetRepository.save(asset);
        videoRepository.save(video);

        return toCompleteResponse(video, asset);
    }

    @Transactional
    public UploadAbortResponse abortUpload(UUID authenticatedUserId, UUID videoId) {
        assertActiveUser(authenticatedUserId);

        Video video = loadOwnedVideoForUpdate(authenticatedUserId, videoId);
        VideoAsset asset = loadOriginalAssetForUpdate(videoId);

        if (video.getProcessingStatus() == VideoProcessingStatus.FAILED
                && video.getDeletedAt() != null
                && (asset.getStatus() == VideoAssetStatus.PENDING_DELETE
                || asset.getStatus() == VideoAssetStatus.DELETE_FAILED
                || asset.getStatus() == VideoAssetStatus.DELETED)) {
            return new UploadAbortResponse(
                    video.getId(),
                    asset.getId(),
                    video.getProcessingStatus(),
                    asset.getStatus()
            );
        }

        if (video.getProcessingStatus() != VideoProcessingStatus.PENDING_UPLOAD
                || asset.getStatus() != VideoAssetStatus.PENDING
                || video.getDeletedAt() != null) {
            throw new VideoUploadException(
                    HttpStatus.CONFLICT,
                    "INVALID_UPLOAD_STATE",
                    "Upload can only be aborted while pending"
            );
        }

        Instant now = Instant.now();
        video.setProcessingStatus(VideoProcessingStatus.FAILED);
        video.setDeletedAt(now);
        asset.setStatus(VideoAssetStatus.PENDING_DELETE);
        asset.setDeletedAt(now);

        videoAssetRepository.save(asset);
        videoRepository.save(video);

        return new UploadAbortResponse(
                video.getId(),
                asset.getId(),
                video.getProcessingStatus(),
                asset.getStatus()
        );
    }

    private void assertActiveUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(AccountDisabledException::new);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccountDisabledException();
        }
    }

    private Video loadOwnedVideoForUpdate(UUID authenticatedUserId, UUID videoId) {
        Video video = videoRepository.findByIdWithChannelForUpdate(videoId)
                .orElseThrow(() -> new VideoUploadException(
                        HttpStatus.NOT_FOUND,
                        "VIDEO_NOT_FOUND",
                        "Video was not found"
                ));
        if (!video.getChannel().getUser().getId().equals(authenticatedUserId)) {
            throw new VideoUploadException(
                    HttpStatus.FORBIDDEN,
                    "VIDEO_OWNERSHIP_REQUIRED",
                    "You do not have permission to modify this video"
            );
        }
        return video;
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

    private static boolean isUploadedOrBeyond(VideoProcessingStatus status) {
        return status == VideoProcessingStatus.UPLOADED
                || status == VideoProcessingStatus.PROCESSING
                || status == VideoProcessingStatus.READY;
    }

    private static UploadCompleteResponse toCompleteResponse(Video video, VideoAsset asset) {
        return new UploadCompleteResponse(
                video.getId(),
                asset.getId(),
                video.getProcessingStatus(),
                asset.getStatus(),
                asset.getFileSizeBytes(),
                asset.getMimeType()
        );
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record PendingUploadTarget(
            UUID videoId,
            UUID assetId,
            UUID channelId,
            String bucket,
            String key,
            String mimeType,
            Long declaredSizeBytes
    ) {
    }

    public record CompletionPreparation(
            PendingUploadTarget pendingTarget,
            UploadCompleteResponse completedResponse
    ) {
        static CompletionPreparation alreadyCompleted(UploadCompleteResponse response) {
            return new CompletionPreparation(null, response);
        }

        static CompletionPreparation pendingVerification(PendingUploadTarget target) {
            return new CompletionPreparation(target, null);
        }
    }
}
