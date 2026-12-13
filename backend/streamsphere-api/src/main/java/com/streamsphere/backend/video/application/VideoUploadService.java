package com.streamsphere.backend.video.application;

import com.streamsphere.backend.video.api.InitiateUploadRequest;
import com.streamsphere.backend.video.api.InitiateUploadResponse;
import com.streamsphere.backend.video.api.RenewUploadUrlResponse;
import com.streamsphere.backend.video.api.UploadAbortResponse;
import com.streamsphere.backend.video.api.UploadCompleteResponse;
import com.streamsphere.backend.video.application.VideoUploadTxService.CompletionPreparation;
import com.streamsphere.backend.video.application.VideoUploadTxService.PendingUploadTarget;
import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoProcessingStatus;
import com.streamsphere.backend.video.infrastructure.S3StorageProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Orchestrates the single-PUT video upload lifecycle while keeping all S3 calls
 * strictly outside PostgreSQL database transactions.
 */
@Service
public class VideoUploadService {

    private final VideoUploadTxService txService;
    private final S3StoragePort s3StoragePort;
    private final S3StorageProperties s3Properties;
    private final MediaMimeTypeResolver mimeTypeResolver;

    public VideoUploadService(
            VideoUploadTxService txService,
            S3StoragePort s3StoragePort,
            S3StorageProperties s3Properties,
            MediaMimeTypeResolver mimeTypeResolver
    ) {
        this.txService = txService;
        this.s3StoragePort = s3StoragePort;
        this.s3Properties = s3Properties;
        this.mimeTypeResolver = mimeTypeResolver;
    }

    public InitiateUploadResponse initiateUpload(UUID authenticatedUserId, InitiateUploadRequest request) {
        if (!s3Properties.isConfigured()) {
            throw new StorageException(StorageException.ErrorCode.NOT_CONFIGURED, "Amazon S3 storage is not configured");
        }

        String normalizedMime = normalizeAndValidateVideoMime(request.mimeType());
        validateDeclaredFileSize(request.fileSizeBytes());

        // Tx 1: Validate ownership and persist PENDING_UPLOAD Video + PENDING ORIGINAL VideoAsset
        PendingUploadTarget target = txService.createPendingUpload(
                authenticatedUserId,
                request,
                s3Properties.bucket(),
                normalizedMime
        );

        // Outside transaction: sign presigned PUT URL
        PresignedUploadResult presigned = s3StoragePort.generatePresignedPutUrl(new PresignPutCommand(
                target.bucket(),
                target.key(),
                target.mimeType(),
                target.declaredSizeBytes(),
                s3Properties.presignedUrlExpiration()
        ));

        return new InitiateUploadResponse(
                target.videoId(),
                target.assetId(),
                target.channelId(),
                VideoProcessingStatus.PENDING_UPLOAD,
                VideoAssetStatus.PENDING,
                presigned.uploadUrl(),
                presigned.signedHeaders(),
                presigned.expiresAt()
        );
    }

    public RenewUploadUrlResponse renewUploadUrl(UUID authenticatedUserId, UUID videoId) {
        if (!s3Properties.isConfigured()) {
            throw new StorageException(StorageException.ErrorCode.NOT_CONFIGURED, "Amazon S3 storage is not configured");
        }

        // Tx 1: Lock and verify PENDING_UPLOAD state without creating new DB rows
        PendingUploadTarget target = txService.loadPendingAssetForRenewal(authenticatedUserId, videoId);

        // Outside transaction: issue fresh presigned PUT URL for the exact same bucket/key
        PresignedUploadResult presigned = s3StoragePort.generatePresignedPutUrl(new PresignPutCommand(
                target.bucket(),
                target.key(),
                target.mimeType(),
                target.declaredSizeBytes(),
                s3Properties.presignedUrlExpiration()
        ));

        return new RenewUploadUrlResponse(
                target.videoId(),
                target.assetId(),
                presigned.uploadUrl(),
                presigned.signedHeaders(),
                presigned.expiresAt()
        );
    }

    public UploadCompleteResponse completeUpload(UUID authenticatedUserId, UUID videoId) {
        // Tx 1: Ownership check + early idempotent return or read target metadata
        CompletionPreparation preparation = txService.prepareCompletion(authenticatedUserId, videoId);
        if (preparation.completedResponse() != null) {
            return preparation.completedResponse();
        }

        PendingUploadTarget target = preparation.pendingTarget();

        // Outside transaction: verify actual uploaded object in S3 via HeadObject
        StoredObjectMetadata metadata = s3StoragePort.headObject(target.bucket(), target.key());

        Long actualSize = metadata.contentLengthBytes();
        if (actualSize == null || actualSize <= 0 || actualSize > s3Properties.maxVideoUploadBytes()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_UPLOAD_OBJECT",
                    "Uploaded S3 object has an invalid content length"
            );
        }
        if (actualSize > s3Properties.multipartThresholdBytes()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "FILE_REQUIRES_MULTIPART",
                    "Uploaded object exceeds single-PUT threshold; use multipart upload instead"
            );
        }

        String normalizedActualMime = MediaMimeTypeResolver.normalizeMimeType(metadata.contentType());
        if (normalizedActualMime == null || !normalizedActualMime.equals(target.mimeType())) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_UPLOAD_OBJECT",
                    "Uploaded S3 object content type does not match expected video MIME type"
            );
        }

        // Verify allowlist again in case configuration changed since initiation
        mimeTypeResolver.resolveVideoExtension(normalizedActualMime);

        // Tx 2: Lock rows, guard against concurrent abort/completion, and mark READY + UPLOADED
        return txService.finalizeCompletion(authenticatedUserId, videoId, actualSize, normalizedActualMime);
    }

    public UploadAbortResponse abortUpload(UUID authenticatedUserId, UUID videoId) {
        return txService.abortUpload(authenticatedUserId, videoId);
    }

    private String normalizeAndValidateVideoMime(String rawMimeType) {
        try {
            mimeTypeResolver.resolveVideoExtension(rawMimeType);
            return MediaMimeTypeResolver.normalizeMimeType(rawMimeType);
        } catch (StorageException ex) {
            throw new VideoUploadException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_MEDIA_TYPE", ex.getMessage());
        }
    }

    private void validateDeclaredFileSize(Long fileSizeBytes) {
        if (fileSizeBytes == null || fileSizeBytes <= 0 || fileSizeBytes > s3Properties.maxVideoUploadBytes()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_SIZE",
                    "File size must be between 1 and " + s3Properties.maxVideoUploadBytes() + " bytes"
            );
        }
        if (fileSizeBytes > s3Properties.multipartThresholdBytes()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "FILE_REQUIRES_MULTIPART",
                    "File size exceeds single-PUT threshold of "
                            + s3Properties.multipartThresholdBytes()
                            + " bytes; use multipart upload instead"
            );
        }
    }
}
