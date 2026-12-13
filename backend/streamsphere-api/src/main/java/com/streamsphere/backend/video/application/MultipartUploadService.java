package com.streamsphere.backend.video.application;

import com.streamsphere.backend.video.api.CompleteMultipartUploadRequest;
import com.streamsphere.backend.video.api.GenerateMultipartPartUrlsRequest;
import com.streamsphere.backend.video.api.InitiateMultipartUploadResponse;
import com.streamsphere.backend.video.api.InitiateUploadRequest;
import com.streamsphere.backend.video.api.MultipartPartUrlsResponse;
import com.streamsphere.backend.video.api.MultipartPartsResponse;
import com.streamsphere.backend.video.api.MultipartUploadAbortResponse;
import com.streamsphere.backend.video.api.MultipartUploadCompleteResponse;
import com.streamsphere.backend.video.api.PartUploadUrlDto;
import com.streamsphere.backend.video.api.UploadedPartInfoDto;
import com.streamsphere.backend.video.application.MultipartUploadPartCalculator.PartPlan;
import com.streamsphere.backend.video.application.MultipartUploadTxService.AbortClaimResult;
import com.streamsphere.backend.video.application.MultipartUploadTxService.CompletionClaimResult;
import com.streamsphere.backend.video.application.MultipartUploadTxService.InitiatingSessionTarget;
import com.streamsphere.backend.video.application.MultipartUploadTxService.SessionSnapshot;
import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoUploadSessionStatus;
import com.streamsphere.backend.video.infrastructure.MultipartUploadProperties;
import com.streamsphere.backend.video.infrastructure.S3StorageProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Orchestrates the multipart video upload lifecycle, ensuring all Amazon S3 operations execute
 * strictly outside PostgreSQL database transactions while delegating fenced state transitions
 * to {@link MultipartUploadTxService}.
 */
@Service
public class MultipartUploadService {

    private static final Logger log = LoggerFactory.getLogger(MultipartUploadService.class);

    private final MultipartUploadTxService txService;
    private final S3StoragePort s3StoragePort;
    private final S3StorageProperties s3Properties;
    private final MultipartUploadProperties multipartProperties;
    private final MediaMimeTypeResolver mimeTypeResolver;

    public MultipartUploadService(
            MultipartUploadTxService txService,
            S3StoragePort s3StoragePort,
            S3StorageProperties s3Properties,
            MultipartUploadProperties multipartProperties,
            MediaMimeTypeResolver mimeTypeResolver
    ) {
        this.txService = txService;
        this.s3StoragePort = s3StoragePort;
        this.s3Properties = s3Properties;
        this.multipartProperties = multipartProperties;
        this.mimeTypeResolver = mimeTypeResolver;
    }

    public InitiateMultipartUploadResponse initiateMultipartUpload(
            UUID authenticatedUserId,
            InitiateUploadRequest request
    ) {
        requireS3Configured();

        String normalizedMime = normalizeAndValidateVideoMime(request.mimeType());
        validateDeclaredMultipartFileSize(request.fileSizeBytes());

        PartPlan plan = MultipartUploadPartCalculator.calculatePartPlan(
                request.fileSizeBytes(),
                s3Properties.multipartPartSizeBytes()
        );

        // Tx 1: Enforce user quota + ownership and commit INITIATING session before calling S3
        InitiatingSessionTarget target = txService.createInitiatingSession(
                authenticatedUserId,
                request,
                s3Properties.bucket(),
                normalizedMime,
                plan.partSizeBytes(),
                plan.expectedPartCount()
        );

        String s3UploadId;
        try {
            // Outside Tx: Initiate multipart upload in S3
            s3UploadId = s3StoragePort.initiateMultipartUpload(new InitiateMultipartCommand(
                    target.bucket(),
                    target.key(),
                    target.mimeType()
            ));
        } catch (RuntimeException ex) {
            try {
                txService.markInitiationFailed(target.sessionId(), target.videoId());
            } catch (RuntimeException cleanupEx) {
                log.warn("Failed to mark INITIATING session failed after S3 initiation error sessionId={}",
                        target.sessionId(), cleanupEx);
            }
            throw ex;
        }

        try {
            // Tx 2: Persist S3 upload ID and transition INITIATING -> ACTIVE
            return txService.activateInitiatingSession(target.sessionId(), target.videoId(), s3UploadId);
        } catch (RuntimeException dbEx) {
            // S3 CreateMultipartUpload succeeded, DB persistence failed -> compensating S3 abort outside tx
            abortOrphanedInitiationQuietly(target.bucket(), target.key(), s3UploadId, target.sessionId());
            try {
                txService.markInitiationFailed(target.sessionId(), target.videoId());
            } catch (RuntimeException cleanupEx) {
                log.warn("Failed to mark INITIATING session failed after activation DB error sessionId={}",
                        target.sessionId(), cleanupEx);
            }
            throw dbEx;
        }
    }

    public MultipartPartUrlsResponse generatePartUrls(
            UUID authenticatedUserId,
            UUID videoId,
            GenerateMultipartPartUrlsRequest request
    ) {
        requireS3Configured();

        if (request == null || request.partNumbers() == null || request.partNumbers().isEmpty()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PART_BATCH",
                    "At least one part number is required"
            );
        }
        int maxBatch = multipartProperties.maxPartUrlsPerRequest();
        if (request.partNumbers().size() > maxBatch) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "TOO_MANY_PARTS_REQUESTED",
                    "At most " + maxBatch + " part URLs may be requested at once"
            );
        }

        // Tx 1 (read-only): Verify ownership, ACTIVE state, and unexpired session
        SessionSnapshot snapshot = txService.loadActiveSessionForPartUrls(authenticatedUserId, videoId);

        TreeSet<Integer> distinctPartNumbers = new TreeSet<>();
        for (Integer partNumber : request.partNumbers()) {
            if (partNumber == null || partNumber < 1 || partNumber > snapshot.expectedPartCount()) {
                throw new VideoUploadException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_PART_NUMBER",
                        "Part number " + partNumber + " must be between 1 and " + snapshot.expectedPartCount()
                );
            }
            distinctPartNumbers.add(partNumber);
        }

        // Outside Tx: Sign UploadPart URLs using exact expected per-part byte length
        List<PartUploadUrlDto> urls = new ArrayList<>(distinctPartNumbers.size());
        for (Integer partNumber : distinctPartNumbers) {
            long expectedLength = MultipartUploadPartCalculator.expectedPartLengthBytes(
                    partNumber,
                    snapshot.expectedFileSizeBytes(),
                    snapshot.partSizeBytes(),
                    snapshot.expectedPartCount()
            );
            PresignedUploadResult presigned = s3StoragePort.generatePresignedPartUrl(new PresignPartCommand(
                    snapshot.bucket(),
                    snapshot.key(),
                    snapshot.s3UploadId(),
                    partNumber,
                    expectedLength,
                    s3Properties.presignedUrlExpiration()
            ));
            urls.add(new PartUploadUrlDto(
                    partNumber,
                    expectedLength,
                    presigned.uploadUrl(),
                    presigned.signedHeaders(),
                    presigned.expiresAt()
            ));
        }

        return new MultipartPartUrlsResponse(snapshot.videoId(), snapshot.sessionId(), urls);
    }

    public MultipartPartsResponse listUploadedParts(UUID authenticatedUserId, UUID videoId) {
        requireS3Configured();

        // Tx 1 (read-only): Verify ownership and active/completing session
        SessionSnapshot snapshot = txService.loadSessionForPartListing(authenticatedUserId, videoId);

        // Outside Tx: Query S3 ListParts as the authoritative part registry
        ListPartsResult listed = s3StoragePort.listParts(snapshot.bucket(), snapshot.key(), snapshot.s3UploadId());
        List<UploadedPartInfoDto> parts = listed.parts().stream()
                .map(p -> new UploadedPartInfoDto(p.partNumber(), p.sizeBytes(), p.eTag(), p.lastModified()))
                .toList();

        return new MultipartPartsResponse(
                snapshot.videoId(),
                snapshot.sessionId(),
                snapshot.status(),
                snapshot.expectedPartCount(),
                snapshot.partSizeBytes(),
                snapshot.expectedFileSizeBytes(),
                parts
        );
    }

    public MultipartUploadCompleteResponse completeMultipartUpload(
            UUID authenticatedUserId,
            UUID videoId,
            CompleteMultipartUploadRequest request
    ) {
        requireS3Configured();

        // Tx 1: Claim completion attempt lease atomically in PostgreSQL (ACTIVE -> COMPLETING or expired lease takeover)
        CompletionClaimResult claim = txService.claimCompletion(authenticatedUserId, videoId);
        if (claim.alreadyCompletedResponse() != null) {
            return claim.alreadyCompletedResponse();
        }

        return completeWithClaim(
                claim.claimed().snapshot(),
                claim.claimed().attemptId(),
                claim.leaseTakeover(),
                request
        );
    }

    public MultipartUploadAbortResponse abortMultipartUpload(UUID authenticatedUserId, UUID videoId) {
        requireS3Configured();

        // Tx 1: Commit ABORTING before calling S3 AbortMultipartUpload
        AbortClaimResult claim = txService.beginAbort(authenticatedUserId, videoId);
        if (claim.alreadyAbortedResponse() != null) {
            return claim.alreadyAbortedResponse();
        }

        return executeS3AbortAndFinalize(claim.abortingTarget());
    }

    MultipartUploadCompleteResponse completeWithClaim(
            SessionSnapshot snapshot,
            UUID attemptId,
            boolean isLeaseTakeover,
            CompleteMultipartUploadRequest clientRequest
    ) {
        // 1. On lease takeover (or recovery), inspect S3 HeadObject first in case prior attempt already completed in S3
        if (isLeaseTakeover) {
            MultipartUploadCompleteResponse recovered = tryFinalizeFromExistingObject(snapshot, attemptId);
            if (recovered != null) {
                return recovered;
            }
        }

        // 2. Fetch authoritative uploaded parts from S3 ListParts outside transactions
        ListPartsResult listedParts;
        try {
            listedParts = s3StoragePort.listParts(snapshot.bucket(), snapshot.key(), snapshot.s3UploadId());
        } catch (StorageException ex) {
            if (ex.getErrorCode() == StorageException.ErrorCode.UPLOAD_NOT_FOUND) {
                MultipartUploadCompleteResponse recovered = tryFinalizeFromExistingObject(snapshot, attemptId);
                if (recovered != null) {
                    return recovered;
                }
                txService.failCompletionIfFenced(
                        snapshot.sessionId(),
                        attemptId,
                        snapshot.videoId(),
                        VideoUploadSessionStatus.FAILED,
                        VideoAssetStatus.FAILED
                );
            }
            // For TIMEOUT/SERVICE_ERROR: preserve COMPLETING state without reverting to ACTIVE
            throw ex;
        }

        // 3. Validate part completeness, sequential numbering, exact part lengths, total size, and optional client ETags
        List<CompletedPartSpec> authoritativeSpecs;
        try {
            authoritativeSpecs = validatePartsAndBuildSpecs(snapshot, listedParts, clientRequest);
        } catch (VideoUploadException validationFailure) {
            handlePreCompletionValidationFailure(snapshot, attemptId);
            throw validationFailure;
        }

        // 4. Recheck attempt ownership in PostgreSQL before dispatching irreversible CompleteMultipartUpload to S3
        txService.verifyAttemptOwnershipBeforeS3Mutation(snapshot.sessionId(), attemptId);

        // 5. Complete multipart upload in S3 using strictly S3-authoritative ETags
        try {
            s3StoragePort.completeMultipartUpload(new CompleteMultipartCommand(
                    snapshot.bucket(),
                    snapshot.key(),
                    snapshot.s3UploadId(),
                    authoritativeSpecs
            ));
        } catch (StorageException ex) {
            if (ex.getErrorCode() == StorageException.ErrorCode.UPLOAD_NOT_FOUND) {
                MultipartUploadCompleteResponse recovered = tryFinalizeFromExistingObject(snapshot, attemptId);
                if (recovered != null) {
                    return recovered;
                }
                txService.failCompletionIfFenced(
                        snapshot.sessionId(),
                        attemptId,
                        snapshot.videoId(),
                        VideoUploadSessionStatus.FAILED,
                        VideoAssetStatus.FAILED
                );
            }
            // Uncertain S3 outcome (timeout / 5xx): NEVER revert COMPLETING -> ACTIVE
            throw ex;
        }

        // 5. Verify final assembled S3 object via HeadObject before committing DB READY + UPLOADED
        StoredObjectMetadata finalObject = s3StoragePort.headObject(snapshot.bucket(), snapshot.key());
        String verifiedMime = validateFinalizedObjectOrFailSession(finalObject, snapshot, attemptId);

        // Tx 2: Conditional fenced PostgreSQL completion
        return txService.finalizeCompletionIfFenced(
                snapshot.sessionId(),
                attemptId,
                snapshot.videoId(),
                finalObject.contentLengthBytes(),
                verifiedMime
        );
    }

    MultipartUploadAbortResponse executeS3AbortAndFinalize(SessionSnapshot target) {
        if (target.s3UploadId() != null && !target.s3UploadId().isBlank()) {
            try {
                s3StoragePort.abortMultipartUpload(new AbortMultipartCommand(
                        target.bucket(),
                        target.key(),
                        target.s3UploadId()
                ));
            } catch (StorageException ex) {
                if (ex.getErrorCode() != StorageException.ErrorCode.UPLOAD_NOT_FOUND) {
                    // Retain ABORTING state on timeout/5xx so user or scheduler can retry
                    throw ex;
                }
            }
        }

        // Tx 2: Mark ABORTED + DELETED only after S3 confirmed abort or NoSuchUpload
        return txService.finalizeAbort(target.sessionId(), target.videoId());
    }

    private MultipartUploadCompleteResponse tryFinalizeFromExistingObject(SessionSnapshot snapshot, UUID attemptId) {
        StoredObjectMetadata existingObject;
        try {
            existingObject = s3StoragePort.headObject(snapshot.bucket(), snapshot.key());
        } catch (StorageException ex) {
            if (ex.getErrorCode() == StorageException.ErrorCode.OBJECT_NOT_FOUND) {
                return null;
            }
            // Ambiguous S3 outcome during recovery: keep COMPLETING
            throw ex;
        }

        String verifiedMime = validateFinalizedObjectOrFailSession(existingObject, snapshot, attemptId);
        return txService.finalizeCompletionIfFenced(
                snapshot.sessionId(),
                attemptId,
                snapshot.videoId(),
                existingObject.contentLengthBytes(),
                verifiedMime
        );
    }

    private String validateFinalizedObjectOrFailSession(
            StoredObjectMetadata metadata,
            SessionSnapshot snapshot,
            UUID attemptId
    ) {
        Long actualSize = metadata.contentLengthBytes();
        if (actualSize == null
                || actualSize <= 0
                || actualSize > s3Properties.maxVideoUploadBytes()
                || actualSize != snapshot.expectedFileSizeBytes()) {
            txService.failCompletionIfFenced(
                    snapshot.sessionId(),
                    attemptId,
                    snapshot.videoId(),
                    VideoUploadSessionStatus.FAILED,
                    VideoAssetStatus.PENDING_DELETE
            );
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_UPLOAD_OBJECT",
                    "Completed S3 object size does not match expected upload size"
            );
        }

        String normalizedActualMime = MediaMimeTypeResolver.normalizeMimeType(metadata.contentType());
        if (normalizedActualMime == null || !normalizedActualMime.equals(snapshot.expectedMimeType())) {
            txService.failCompletionIfFenced(
                    snapshot.sessionId(),
                    attemptId,
                    snapshot.videoId(),
                    VideoUploadSessionStatus.FAILED,
                    VideoAssetStatus.PENDING_DELETE
            );
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_UPLOAD_OBJECT",
                    "Completed S3 object content type does not match expected MIME type"
            );
        }

        try {
            mimeTypeResolver.resolveVideoExtension(normalizedActualMime);
        } catch (StorageException ex) {
            txService.failCompletionIfFenced(
                    snapshot.sessionId(),
                    attemptId,
                    snapshot.videoId(),
                    VideoUploadSessionStatus.FAILED,
                    VideoAssetStatus.PENDING_DELETE
            );
            throw new VideoUploadException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_MEDIA_TYPE", ex.getMessage());
        }

        return normalizedActualMime;
    }

    private void handlePreCompletionValidationFailure(SessionSnapshot snapshot, UUID attemptId) {
        if (!snapshot.expiresAt().isAfter(Instant.now())) {
            txService.verifyAttemptOwnershipBeforeS3Mutation(snapshot.sessionId(), attemptId);
            boolean abortedInS3 = false;
            if (snapshot.s3UploadId() != null && !snapshot.s3UploadId().isBlank()) {
                try {
                    s3StoragePort.abortMultipartUpload(new AbortMultipartCommand(
                            snapshot.bucket(),
                            snapshot.key(),
                            snapshot.s3UploadId()
                    ));
                    abortedInS3 = true;
                } catch (StorageException ex) {
                    if (ex.getErrorCode() == StorageException.ErrorCode.UPLOAD_NOT_FOUND) {
                        abortedInS3 = true;
                    }
                }
            } else {
                abortedInS3 = true;
            }
            if (abortedInS3) {
                txService.failCompletionIfFenced(
                        snapshot.sessionId(),
                        attemptId,
                        snapshot.videoId(),
                        VideoUploadSessionStatus.EXPIRED,
                        VideoAssetStatus.DELETED
                );
            }
            return;
        }

        // CompleteMultipartUpload was NOT called and S3 deterministically confirmed incomplete/invalid parts:
        // safely revert COMPLETING -> ACTIVE via fenced write so upload can continue.
        txService.revertCompletionToActiveIfFenced(snapshot.sessionId(), attemptId, snapshot.videoId());
    }

    private List<CompletedPartSpec> validatePartsAndBuildSpecs(
            SessionSnapshot snapshot,
            ListPartsResult listedParts,
            CompleteMultipartUploadRequest clientRequest
    ) {
        List<ListedUploadPart> s3Parts = listedParts.parts();
        if (s3Parts.size() != snapshot.expectedPartCount()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INCOMPLETE_MULTIPART_PARTS",
                    "Expected " + snapshot.expectedPartCount() + " uploaded parts in S3, found " + s3Parts.size()
            );
        }

        Map<Integer, String> clientETagsByPart = extractClientETagsIfPresent(clientRequest, snapshot.expectedPartCount());

        long totalBytes = 0L;
        List<CompletedPartSpec> authoritativeSpecs = new ArrayList<>(s3Parts.size());

        for (int i = 0; i < s3Parts.size(); i++) {
            int expectedPartNumber = i + 1;
            ListedUploadPart s3Part = s3Parts.get(i);
            if (s3Part.partNumber() != expectedPartNumber) {
                throw new VideoUploadException(
                        HttpStatus.BAD_REQUEST,
                        "INCOMPLETE_MULTIPART_PARTS",
                        "Missing or out-of-sequence uploaded part " + expectedPartNumber
                );
            }

            long expectedLength = MultipartUploadPartCalculator.expectedPartLengthBytes(
                    expectedPartNumber,
                    snapshot.expectedFileSizeBytes(),
                    snapshot.partSizeBytes(),
                    snapshot.expectedPartCount()
            );
            if (s3Part.sizeBytes() != expectedLength) {
                throw new VideoUploadException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_PART_SIZE",
                        "Part " + expectedPartNumber + " expected " + expectedLength
                                + " bytes but S3 reported " + s3Part.sizeBytes() + " bytes"
                );
            }
            if (expectedPartNumber < snapshot.expectedPartCount()
                    && s3Part.sizeBytes() < MultipartUploadPartCalculator.MIN_PART_SIZE_BYTES) {
                throw new VideoUploadException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_PART_SIZE",
                        "Non-final part " + expectedPartNumber + " is below S3 minimum 5 MiB size"
                );
            }

            String s3AuthoritativeETag = s3Part.eTag();
            String comparableS3ETag = MultipartUploadPartCalculator.normalizeETagForComparison(s3AuthoritativeETag);
            if (comparableS3ETag == null) {
                throw new VideoUploadException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_PART_ETAG",
                        "S3 returned blank ETag for part " + expectedPartNumber
                );
            }

            if (clientETagsByPart != null) {
                String browserRawETag = clientETagsByPart.get(expectedPartNumber);
                String comparableBrowserETag = MultipartUploadPartCalculator.normalizeETagForComparison(browserRawETag);
                // Case-sensitive exact comparison after optional outer quote/whitespace normalization
                if (!comparableS3ETag.equals(comparableBrowserETag)) {
                    throw new VideoUploadException(
                            HttpStatus.BAD_REQUEST,
                            "ETAG_MISMATCH",
                            "Supplied ETag for part " + expectedPartNumber + " does not match S3 authoritative ETag"
                    );
                }
            }

            totalBytes += s3Part.sizeBytes();
            // Always forward S3's exact authoritative ETag rather than browser-supplied input
            authoritativeSpecs.add(new CompletedPartSpec(expectedPartNumber, s3AuthoritativeETag));
        }

        if (totalBytes != snapshot.expectedFileSizeBytes()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PART_SIZE",
                    "Sum of uploaded parts (" + totalBytes + ") does not match expected file size ("
                            + snapshot.expectedFileSizeBytes() + ")"
            );
        }

        return authoritativeSpecs;
    }

    private Map<Integer, String> extractClientETagsIfPresent(
            CompleteMultipartUploadRequest clientRequest,
            int expectedPartCount
    ) {
        if (clientRequest == null || clientRequest.parts() == null) {
            return null;
        }
        List<CompleteMultipartUploadRequest.ClientPartETag> entries = clientRequest.parts();
        if (entries.size() != expectedPartCount) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PART_BATCH",
                    "Client part manifest must include all " + expectedPartCount + " parts when supplied"
            );
        }
        Map<Integer, String> byPart = new LinkedHashMap<>(entries.size());
        for (CompleteMultipartUploadRequest.ClientPartETag entry : entries) {
            if (entry == null || entry.partNumber() == null
                    || entry.partNumber() < 1 || entry.partNumber() > expectedPartCount) {
                throw new VideoUploadException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_PART_NUMBER",
                        "Client part manifest contains out-of-range part number"
                );
            }
            if (byPart.putIfAbsent(entry.partNumber(), entry.eTag()) != null) {
                throw new VideoUploadException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_PART_BATCH",
                        "Client part manifest contains duplicate partNumber=" + entry.partNumber()
                );
            }
        }
        return byPart;
    }

    private void abortOrphanedInitiationQuietly(String bucket, String key, String s3UploadId, UUID sessionId) {
        try {
            s3StoragePort.abortMultipartUpload(new AbortMultipartCommand(bucket, key, s3UploadId));
        } catch (RuntimeException abortEx) {
            log.warn("Compensating S3 AbortMultipartUpload failed after DB activation failure sessionId={}",
                    sessionId, abortEx);
        }
    }

    private void requireS3Configured() {
        if (!s3Properties.isConfigured()) {
            throw new StorageException(StorageException.ErrorCode.NOT_CONFIGURED, "Amazon S3 storage is not configured");
        }
    }

    private String normalizeAndValidateVideoMime(String rawMimeType) {
        try {
            mimeTypeResolver.resolveVideoExtension(rawMimeType);
            return MediaMimeTypeResolver.normalizeMimeType(rawMimeType);
        } catch (StorageException ex) {
            throw new VideoUploadException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_MEDIA_TYPE", ex.getMessage());
        }
    }

    private void validateDeclaredMultipartFileSize(Long fileSizeBytes) {
        if (fileSizeBytes == null || fileSizeBytes <= 0 || fileSizeBytes > s3Properties.maxVideoUploadBytes()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_SIZE",
                    "File size must be between 1 and " + s3Properties.maxVideoUploadBytes() + " bytes"
            );
        }
        if (fileSizeBytes <= s3Properties.multipartThresholdBytes()) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "FILE_BELOW_MULTIPART_THRESHOLD",
                    "File size does not exceed multipart threshold of "
                            + s3Properties.multipartThresholdBytes()
                            + " bytes; use single-PUT upload instead"
            );
        }
    }
}
