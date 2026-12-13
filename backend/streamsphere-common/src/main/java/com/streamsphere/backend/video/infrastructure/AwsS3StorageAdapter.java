package com.streamsphere.backend.video.infrastructure;

import com.streamsphere.backend.video.application.AbortMultipartCommand;
import com.streamsphere.backend.video.application.CompleteMultipartCommand;
import com.streamsphere.backend.video.application.CompletedPartSpec;
import com.streamsphere.backend.video.application.DownloadObjectCommand;
import com.streamsphere.backend.video.application.InitiateMultipartCommand;
import com.streamsphere.backend.video.application.ListPartsResult;
import com.streamsphere.backend.video.application.ListedUploadPart;
import com.streamsphere.backend.video.application.PresignPartCommand;
import com.streamsphere.backend.video.application.PresignPutCommand;
import com.streamsphere.backend.video.application.PresignedUploadResult;
import com.streamsphere.backend.video.application.S3StoragePort;
import com.streamsphere.backend.video.application.StorageException;
import com.streamsphere.backend.video.application.StoredObjectMetadata;
import com.streamsphere.backend.video.application.UploadFileCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListPartsRequest;
import software.amazon.awssdk.services.s3.model.ListPartsResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.Part;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedUploadPartRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.UploadPartPresignRequest;

import java.io.IOException;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class AwsS3StorageAdapter implements S3StoragePort {

    private static final Logger log = LoggerFactory.getLogger(AwsS3StorageAdapter.class);
    private static final int MAX_MULTIPART_PARTS = 10_000;
    private static final int LIST_PARTS_PAGE_SIZE = 1_000;
    private static final int MAX_LIST_PARTS_PAGES = 20;

    private final S3StorageProperties properties;
    private final ObjectProvider<S3Client> s3ClientProvider;
    private final ObjectProvider<S3Presigner> s3PresignerProvider;

    public AwsS3StorageAdapter(
            S3StorageProperties properties,
            ObjectProvider<S3Client> s3ClientProvider,
            ObjectProvider<S3Presigner> s3PresignerProvider
    ) {
        this.properties = properties;
        this.s3ClientProvider = s3ClientProvider;
        this.s3PresignerProvider = s3PresignerProvider;
    }

    @Override
    public PresignedUploadResult generatePresignedPutUrl(PresignPutCommand command) {
        if (command == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "PresignPutCommand must not be null");
        }
        String bucket = resolveBucket(command.bucket());
        requireNonBlank(command.key(), "Object key");
        requireNonBlank(command.contentType(), "Content-Type");
        if (command.contentLengthBytes() <= 0) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "contentLengthBytes must be strictly positive"
            );
        }

        Duration expiration = resolveExpiration(command.expiration());
        S3Presigner presigner = requirePresigner();

        try {
            PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(command.key().trim())
                    .contentType(command.contentType().trim())
                    .contentLength(command.contentLengthBytes())
                    .build();

            PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                    .signatureDuration(expiration)
                    .putObjectRequest(putObjectRequest)
                    .build();

            PresignedPutObjectRequest presigned = presigner.presignPutObject(presignRequest);

            Map<String, String> signedHeaders = flattenHeaders(presigned.signedHeaders());
            Instant expiresAt = presigned.expiration() != null
                    ? presigned.expiration()
                    : Instant.now().plus(expiration);

            log.debug("Generated presigned PUT URL for bucket={} key={} expiresAt={}",
                    bucket, command.key().trim(), expiresAt);

            return new PresignedUploadResult(
                    presigned.url().toURI(),
                    signedHeaders,
                    expiresAt
            );
        } catch (URISyntaxException ex) {
            throw new StorageException(StorageException.ErrorCode.SERVICE_ERROR, "Malformed presigned S3 URI", ex);
        } catch (SdkException ex) {
            throw translateException("presignPutObject", bucket, command.key(), ex);
        }
    }

    @Override
    public StoredObjectMetadata headObject(String bucket, String key) {
        String targetBucket = resolveBucket(bucket);
        requireNonBlank(key, "Object key");
        S3Client client = requireClient();

        try {
            HeadObjectResponse response = client.headObject(
                    HeadObjectRequest.builder()
                            .bucket(targetBucket)
                            .key(key.trim())
                            .build()
            );

            return new StoredObjectMetadata(
                    targetBucket,
                    key.trim(),
                    response.contentLength(),
                    response.contentType(),
                    response.eTag(),
                    response.lastModified()
            );
        } catch (SdkException ex) {
            throw translateException("headObject", targetBucket, key, ex);
        }
    }

    @Override
    public void deleteObject(String bucket, String key) {
        String targetBucket = resolveBucket(bucket);
        requireNonBlank(key, "Object key");
        S3Client client = requireClient();

        try {
            client.deleteObject(
                    DeleteObjectRequest.builder()
                            .bucket(targetBucket)
                            .key(key.trim())
                            .build()
            );
            log.debug("Deleted S3 object bucket={} key={}", targetBucket, key.trim());
        } catch (SdkException ex) {
            throw translateException("deleteObject", targetBucket, key, ex);
        }
    }

    @Override
    public StoredObjectMetadata downloadToFile(DownloadObjectCommand command) {
        if (command == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "DownloadObjectCommand must not be null");
        }
        String targetBucket = resolveBucket(command.bucket());
        requireNonBlank(command.key(), "Object key");
        Path destination = command.destinationFile();
        if (destination == null || Files.isDirectory(destination)) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "destinationFile must be a non-null file path"
            );
        }

        S3Client client = requireClient();
        String trimmedKey = command.key().trim();

        try {
            Path parent = destination.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }

            try (ResponseInputStream<GetObjectResponse> input = client.getObject(
                    GetObjectRequest.builder()
                            .bucket(targetBucket)
                            .key(trimmedKey)
                            .build()
            ); OutputStream output = Files.newOutputStream(
                    destination,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE
            )) {
                long bytesCopied = input.transferTo(output);
                GetObjectResponse response = input.response();
                Long reportedLength = (response != null && response.contentLength() != null)
                        ? response.contentLength()
                        : bytesCopied;
                log.debug("Downloaded S3 object bucket={} key={} bytes={}", targetBucket, trimmedKey, bytesCopied);
                return new StoredObjectMetadata(
                        targetBucket,
                        trimmedKey,
                        reportedLength,
                        response != null ? response.contentType() : null,
                        response != null ? response.eTag() : null,
                        response != null ? response.lastModified() : null
                );
            }
        } catch (SdkException ex) {
            deleteQuietly(destination);
            throw translateException("getObject", targetBucket, trimmedKey, ex);
        } catch (IOException ex) {
            deleteQuietly(destination);
            throw new StorageException(
                    StorageException.ErrorCode.SERVICE_ERROR,
                    "Failed writing downloaded S3 object to local file",
                    ex
            );
        }
    }

    @Override
    public StoredObjectMetadata uploadFile(UploadFileCommand command) {
        if (command == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "UploadFileCommand must not be null");
        }
        String targetBucket = resolveBucket(command.bucket());
        requireNonBlank(command.key(), "Object key");
        requireNonBlank(command.contentType(), "Content-Type");
        Path sourceFile = command.sourceFile();
        if (sourceFile == null || !Files.isRegularFile(sourceFile) || !Files.isReadable(sourceFile)) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "sourceFile must reference an existing readable file"
            );
        }

        S3Client client = requireClient();
        String trimmedKey = command.key().trim();
        String trimmedContentType = command.contentType().trim();

        try {
            long fileSize = Files.size(sourceFile);
            PutObjectRequest.Builder reqBuilder = PutObjectRequest.builder()
                    .bucket(targetBucket)
                    .key(trimmedKey)
                    .contentType(trimmedContentType)
                    .contentLength(fileSize);
            if (command.cacheControl() != null && !command.cacheControl().isBlank()) {
                reqBuilder.cacheControl(command.cacheControl().trim());
            }

            PutObjectResponse response = client.putObject(reqBuilder.build(), sourceFile);
            log.debug("Uploaded local file to S3 bucket={} key={} bytes={}", targetBucket, trimmedKey, fileSize);
            return new StoredObjectMetadata(
                    targetBucket,
                    trimmedKey,
                    fileSize,
                    trimmedContentType,
                    response != null ? response.eTag() : null,
                    null
            );
        } catch (SdkException ex) {
            throw translateException("putObject", targetBucket, trimmedKey, ex);
        } catch (IOException ex) {
            throw new StorageException(
                    StorageException.ErrorCode.SERVICE_ERROR,
                    "Failed reading local file for S3 upload",
                    ex
            );
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Preserve the primary failure rather than masking it with cleanup failure.
        }
    }

    @Override
    public String initiateMultipartUpload(InitiateMultipartCommand command) {
        if (command == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "InitiateMultipartCommand must not be null");
        }
        String targetBucket = resolveBucket(command.bucket());
        requireNonBlank(command.key(), "Object key");
        requireNonBlank(command.contentType(), "Content-Type");
        S3Client client = requireClient();

        String trimmedKey = command.key().trim();
        try {
            CreateMultipartUploadResponse response = client.createMultipartUpload(
                    CreateMultipartUploadRequest.builder()
                            .bucket(targetBucket)
                            .key(trimmedKey)
                            .contentType(command.contentType().trim())
                            .build()
            );
            if (response == null || response.uploadId() == null || response.uploadId().isBlank()) {
                throw new StorageException(
                        StorageException.ErrorCode.SERVICE_ERROR,
                        "S3 CreateMultipartUpload returned a blank uploadId"
                );
            }
            log.debug("Initiated S3 multipart upload bucket={} key={}", targetBucket, trimmedKey);
            return response.uploadId().trim();
        } catch (SdkException ex) {
            throw translateException("createMultipartUpload", targetBucket, trimmedKey, ex);
        }
    }

    @Override
    public PresignedUploadResult generatePresignedPartUrl(PresignPartCommand command) {
        if (command == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "PresignPartCommand must not be null");
        }
        String targetBucket = resolveBucket(command.bucket());
        requireNonBlank(command.key(), "Object key");
        requireNonBlank(command.uploadId(), "Upload ID");
        if (command.partNumber() < 1 || command.partNumber() > MAX_MULTIPART_PARTS) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "partNumber must be between 1 and " + MAX_MULTIPART_PARTS
            );
        }
        if (command.partSizeBytes() <= 0) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "partSizeBytes must be strictly positive"
            );
        }

        Duration expiration = resolveExpiration(command.expiration());
        S3Presigner presigner = requirePresigner();
        String trimmedKey = command.key().trim();

        try {
            UploadPartRequest uploadPartRequest = UploadPartRequest.builder()
                    .bucket(targetBucket)
                    .key(trimmedKey)
                    .uploadId(command.uploadId().trim())
                    .partNumber(command.partNumber())
                    .contentLength(command.partSizeBytes())
                    .build();

            UploadPartPresignRequest presignRequest = UploadPartPresignRequest.builder()
                    .signatureDuration(expiration)
                    .uploadPartRequest(uploadPartRequest)
                    .build();

            PresignedUploadPartRequest presigned = presigner.presignUploadPart(presignRequest);
            Map<String, String> signedHeaders = flattenHeaders(presigned.signedHeaders());
            Instant expiresAt = presigned.expiration() != null
                    ? presigned.expiration()
                    : Instant.now().plus(expiration);

            log.debug("Generated presigned UploadPart URL for bucket={} key={} partNumber={} expiresAt={}",
                    targetBucket, trimmedKey, command.partNumber(), expiresAt);

            return new PresignedUploadResult(
                    presigned.url().toURI(),
                    signedHeaders,
                    expiresAt
            );
        } catch (URISyntaxException ex) {
            throw new StorageException(StorageException.ErrorCode.SERVICE_ERROR, "Malformed presigned S3 part URI", ex);
        } catch (SdkException ex) {
            throw translateException("presignUploadPart", targetBucket, trimmedKey, ex);
        }
    }

    @Override
    public ListPartsResult listParts(String bucket, String key, String uploadId) {
        String targetBucket = resolveBucket(bucket);
        requireNonBlank(key, "Object key");
        requireNonBlank(uploadId, "Upload ID");
        S3Client client = requireClient();

        String trimmedKey = key.trim();
        String trimmedUploadId = uploadId.trim();

        try {
            Integer marker = null;
            int pageCount = 0;
            List<ListedUploadPart> aggregated = new ArrayList<>();
            Set<Integer> seenPartNumbers = new HashSet<>();

            while (true) {
                pageCount++;
                if (pageCount > MAX_LIST_PARTS_PAGES) {
                    throw new StorageException(
                            StorageException.ErrorCode.SERVICE_ERROR,
                            "S3 ListParts exceeded maximum pagination page limit"
                    );
                }

                ListPartsRequest.Builder reqBuilder = ListPartsRequest.builder()
                        .bucket(targetBucket)
                        .key(trimmedKey)
                        .uploadId(trimmedUploadId)
                        .maxParts(LIST_PARTS_PAGE_SIZE);
                if (marker != null) {
                    reqBuilder.partNumberMarker(marker);
                }

                ListPartsResponse response = client.listParts(reqBuilder.build());
                if (response == null) {
                    throw new StorageException(
                            StorageException.ErrorCode.SERVICE_ERROR,
                            "S3 ListParts returned a null response"
                    );
                }

                if (response.parts() != null) {
                    for (Part part : response.parts()) {
                        if (part == null) {
                            throw new StorageException(
                                    StorageException.ErrorCode.SERVICE_ERROR,
                                    "S3 ListParts returned a null part entry"
                            );
                        }
                        Integer partNumber = part.partNumber();
                        if (partNumber == null || partNumber < 1 || partNumber > MAX_MULTIPART_PARTS) {
                            throw new StorageException(
                                    StorageException.ErrorCode.SERVICE_ERROR,
                                    "S3 ListParts returned out-of-range partNumber=" + partNumber
                            );
                        }
                        if (!seenPartNumbers.add(partNumber)) {
                            throw new StorageException(
                                    StorageException.ErrorCode.SERVICE_ERROR,
                                    "S3 ListParts returned duplicate partNumber=" + partNumber
                            );
                        }
                        Long size = part.size();
                        if (size == null || size <= 0) {
                            throw new StorageException(
                                    StorageException.ErrorCode.SERVICE_ERROR,
                                    "S3 ListParts returned invalid part size for partNumber=" + partNumber
                            );
                        }
                        String normalizedETag = normalizeETag(part.eTag());
                        if (normalizedETag == null) {
                            throw new StorageException(
                                    StorageException.ErrorCode.SERVICE_ERROR,
                                    "S3 ListParts returned blank ETag for partNumber=" + partNumber
                            );
                        }
                        aggregated.add(new ListedUploadPart(partNumber, normalizedETag, size, part.lastModified()));
                    }
                }

                if (aggregated.size() > MAX_MULTIPART_PARTS) {
                    throw new StorageException(
                            StorageException.ErrorCode.SERVICE_ERROR,
                            "S3 ListParts exceeded maximum supported part count of " + MAX_MULTIPART_PARTS
                    );
                }

                if (!Boolean.TRUE.equals(response.isTruncated())) {
                    break;
                }

                Integer nextMarker = response.nextPartNumberMarker();
                if (nextMarker == null || nextMarker <= 0 || (marker != null && nextMarker <= marker)) {
                    throw new StorageException(
                            StorageException.ErrorCode.SERVICE_ERROR,
                            "S3 ListParts truncated response had invalid nextPartNumberMarker=" + nextMarker
                    );
                }
                marker = nextMarker;
            }

            aggregated.sort(Comparator.comparingInt(ListedUploadPart::partNumber));
            return new ListPartsResult(aggregated);
        } catch (SdkException ex) {
            throw translateException("listParts", targetBucket, trimmedKey, ex);
        }
    }

    @Override
    public void completeMultipartUpload(CompleteMultipartCommand command) {
        if (command == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "CompleteMultipartCommand must not be null");
        }
        String targetBucket = resolveBucket(command.bucket());
        requireNonBlank(command.key(), "Object key");
        requireNonBlank(command.uploadId(), "Upload ID");
        if (command.parts() == null || command.parts().isEmpty() || command.parts().size() > MAX_MULTIPART_PARTS) {
            throw new StorageException(
                    StorageException.ErrorCode.INVALID_INPUT,
                    "Completed parts count must be between 1 and " + MAX_MULTIPART_PARTS
            );
        }

        List<CompletedPartSpec> sortedSpecs = new ArrayList<>(command.parts());
        sortedSpecs.sort(Comparator.comparingInt(CompletedPartSpec::partNumber));

        Set<Integer> seen = new HashSet<>();
        List<CompletedPart> completedParts = new ArrayList<>(sortedSpecs.size());
        for (CompletedPartSpec spec : sortedSpecs) {
            if (spec == null || spec.partNumber() < 1 || spec.partNumber() > MAX_MULTIPART_PARTS) {
                throw new StorageException(
                        StorageException.ErrorCode.INVALID_INPUT,
                        "Completed partNumber must be between 1 and " + MAX_MULTIPART_PARTS
                );
            }
            if (!seen.add(spec.partNumber())) {
                throw new StorageException(
                        StorageException.ErrorCode.INVALID_INPUT,
                        "Duplicate partNumber in completion request: " + spec.partNumber()
                );
            }
            String normalizedETag = normalizeETag(spec.eTag());
            if (normalizedETag == null) {
                throw new StorageException(
                        StorageException.ErrorCode.INVALID_INPUT,
                        "ETag must not be blank for partNumber=" + spec.partNumber()
                );
            }
            completedParts.add(CompletedPart.builder()
                    .partNumber(spec.partNumber())
                    .eTag(normalizedETag)
                    .build());
        }

        S3Client client = requireClient();
        String trimmedKey = command.key().trim();
        try {
            client.completeMultipartUpload(
                    CompleteMultipartUploadRequest.builder()
                            .bucket(targetBucket)
                            .key(trimmedKey)
                            .uploadId(command.uploadId().trim())
                            .multipartUpload(CompletedMultipartUpload.builder()
                                    .parts(completedParts)
                                    .build())
                            .build()
            );
            log.debug("Completed S3 multipart upload bucket={} key={} parts={}",
                    targetBucket, trimmedKey, completedParts.size());
        } catch (SdkException ex) {
            throw translateException("completeMultipartUpload", targetBucket, trimmedKey, ex);
        }
    }

    @Override
    public void abortMultipartUpload(AbortMultipartCommand command) {
        if (command == null) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, "AbortMultipartCommand must not be null");
        }
        String targetBucket = resolveBucket(command.bucket());
        requireNonBlank(command.key(), "Object key");
        requireNonBlank(command.uploadId(), "Upload ID");
        S3Client client = requireClient();

        String trimmedKey = command.key().trim();
        try {
            client.abortMultipartUpload(
                    AbortMultipartUploadRequest.builder()
                            .bucket(targetBucket)
                            .key(trimmedKey)
                            .uploadId(command.uploadId().trim())
                            .build()
            );
            log.debug("Aborted S3 multipart upload bucket={} key={}", targetBucket, trimmedKey);
        } catch (SdkException ex) {
            StorageException translated = translateException("abortMultipartUpload", targetBucket, trimmedKey, ex);
            if (translated.getErrorCode() == StorageException.ErrorCode.UPLOAD_NOT_FOUND) {
                log.debug("Multipart upload already absent during abort (NoSuchUpload) bucket={} key={}",
                        targetBucket, trimmedKey);
                return;
            }
            throw translated;
        }
    }

    public static String normalizeETag(String rawETag) {
        if (rawETag == null) {
            return null;
        }
        String trimmed = rawETag.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private Duration resolveExpiration(Duration overrideExpiration) {
        return (overrideExpiration != null && !overrideExpiration.isNegative() && !overrideExpiration.isZero())
                ? overrideExpiration
                : properties.presignedUrlExpiration();
    }

    private S3Client requireClient() {
        if (!properties.isConfigured()) {
            throw new StorageException(StorageException.ErrorCode.NOT_CONFIGURED, "Amazon S3 storage is not configured");
        }
        S3Client client = s3ClientProvider.getIfAvailable();
        if (client == null) {
            throw new StorageException(StorageException.ErrorCode.NOT_CONFIGURED, "Amazon S3 client bean is unavailable");
        }
        return client;
    }

    private S3Presigner requirePresigner() {
        if (!properties.isConfigured()) {
            throw new StorageException(StorageException.ErrorCode.NOT_CONFIGURED, "Amazon S3 storage is not configured");
        }
        S3Presigner presigner = s3PresignerProvider.getIfAvailable();
        if (presigner == null) {
            throw new StorageException(StorageException.ErrorCode.NOT_CONFIGURED, "Amazon S3 presigner bean is unavailable");
        }
        return presigner;
    }

    private String resolveBucket(String overrideBucket) {
        if (overrideBucket != null && !overrideBucket.isBlank()) {
            return overrideBucket.trim();
        }
        if (properties.isConfigured()) {
            return properties.bucket();
        }
        throw new StorageException(StorageException.ErrorCode.NOT_CONFIGURED, "Amazon S3 storage bucket is not configured");
    }

    private static void requireNonBlank(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new StorageException(StorageException.ErrorCode.INVALID_INPUT, label + " must not be blank");
        }
    }

    private static Map<String, String> flattenHeaders(Map<String, List<String>> rawHeaders) {
        Map<String, String> flattened = new LinkedHashMap<>();
        if (rawHeaders != null) {
            for (Map.Entry<String, List<String>> entry : rawHeaders.entrySet()) {
                if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                    flattened.put(entry.getKey(), String.join(",", entry.getValue()));
                }
            }
        }
        return Map.copyOf(flattened);
    }

    private static StorageException translateException(String operation, String bucket, String key, SdkException ex) {
        if (ex instanceof NoSuchKeyException) {
            return new StorageException(
                    StorageException.ErrorCode.OBJECT_NOT_FOUND,
                    "S3 object not found during " + operation + " (bucket=" + bucket + ", key=" + key + ")",
                    ex
            );
        }
        if (ex instanceof S3Exception s3Ex) {
            String awsErrorCode = s3Ex.awsErrorDetails() != null ? s3Ex.awsErrorDetails().errorCode() : null;
            if ("NoSuchUpload".equals(awsErrorCode)) {
                return new StorageException(
                        StorageException.ErrorCode.UPLOAD_NOT_FOUND,
                        "S3 multipart upload not found during " + operation + " (bucket=" + bucket + ", key=" + key + ")",
                        ex
                );
            }
            int statusCode = s3Ex.statusCode();
            if (statusCode == 404) {
                return new StorageException(
                        StorageException.ErrorCode.OBJECT_NOT_FOUND,
                        "S3 object not found during " + operation + " (bucket=" + bucket + ", key=" + key + ")",
                        ex
                );
            }
            if (statusCode == 403) {
                return new StorageException(
                        StorageException.ErrorCode.ACCESS_DENIED,
                        "Access denied during S3 " + operation,
                        ex
                );
            }
            return new StorageException(
                    StorageException.ErrorCode.SERVICE_ERROR,
                    "S3 error (" + statusCode + ") during " + operation,
                    ex
            );
        }
        if (isTimeout(ex)) {
            return new StorageException(
                    StorageException.ErrorCode.TIMEOUT,
                    "S3 operation timed out during " + operation,
                    ex
            );
        }
        return new StorageException(
                StorageException.ErrorCode.SERVICE_ERROR,
                "Unexpected AWS SDK failure during S3 " + operation,
                ex
        );
    }

    private static boolean isTimeout(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ApiCallTimeoutException
                    || current instanceof ApiCallAttemptTimeoutException
                    || current instanceof SocketTimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
