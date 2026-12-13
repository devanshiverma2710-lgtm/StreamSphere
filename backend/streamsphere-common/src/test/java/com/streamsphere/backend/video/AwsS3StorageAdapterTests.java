package com.streamsphere.backend.video;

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
import com.streamsphere.backend.video.infrastructure.AwsS3StorageAdapter;
import com.streamsphere.backend.video.infrastructure.S3StorageConfig;
import com.streamsphere.backend.video.infrastructure.S3StorageProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.util.UriComponentsBuilder;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadResponse;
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
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.ByteArrayInputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = {S3StorageConfig.class, AwsS3StorageAdapter.class})
@ActiveProfiles("test")
class AwsS3StorageAdapterTests {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private S3StoragePort contextStoragePort;

    @Autowired
    private S3StorageProperties contextProperties;

    @Test
    void applicationStartsCleanlyWhenS3IsUnconfiguredAndOperationsFailSafely() {
        assertThat(contextProperties.isConfigured()).isFalse();
        assertThat(applicationContext.getBeanProvider(S3Client.class).getIfAvailable()).isNull();
        assertThat(applicationContext.getBeanProvider(S3Presigner.class).getIfAvailable()).isNull();

        assertThatThrownBy(() -> contextStoragePort.headObject(null, "channels/a/videos/b/original/source.mp4"))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.NOT_CONFIGURED);

        assertThatThrownBy(() -> contextStoragePort.generatePresignedPutUrl(
                new PresignPutCommand(null, "channels/a/videos/b/original/source.mp4", "video/mp4", 1024L, null)
        ))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.NOT_CONFIGURED);
    }

    @Test
    void generatesPresignedPutUrlWithConfiguredBucketRegionExpirationAndSignedHeaders() {
        S3StorageProperties props = configuredProperties(URI.create("http://localhost:4566"), true);
        String key = "channels/" + UUID.randomUUID() + "/videos/" + UUID.randomUUID() + "/original/source.mp4";

        try (S3Presigner presigner = S3Presigner.builder()
                .region(Region.of(props.region()))
                .endpointOverride(props.endpointOverride())
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("test-access-key", "test-secret-key")
                ))
                .build()) {

            AwsS3StorageAdapter adapter = new AwsS3StorageAdapter(
                    props,
                    emptyProvider(),
                    fixedProvider(presigner)
            );

            Instant before = Instant.now();
            PresignedUploadResult result = adapter.generatePresignedPutUrl(
                    new PresignPutCommand(null, key, "video/mp4", 5_242_880L, Duration.ofMinutes(10))
            );
            Instant after = Instant.now();

            assertThat(result.uploadUrl().getHost()).isEqualTo("localhost");
            assertThat(result.uploadUrl().getPort()).isEqualTo(4566);
            assertThat(result.uploadUrl().getPath()).isEqualTo("/" + props.bucket() + "/" + key);

            var queryParams = UriComponentsBuilder.fromUri(result.uploadUrl()).build().getQueryParams();
            assertThat(queryParams.getFirst("X-Amz-Expires")).isEqualTo("600");
            assertThat(queryParams.getFirst("X-Amz-Algorithm")).isEqualTo("AWS4-HMAC-SHA256");
            String decodedCredential = URLDecoder.decode(queryParams.getFirst("X-Amz-Credential"), StandardCharsets.UTF_8);
            assertThat(decodedCredential).contains("/us-east-1/s3/aws4_request");
            assertThat(queryParams.getFirst("X-Amz-Signature")).isNotBlank();

            // Verify empirically what AWS SDK v2 includes in X-Amz-SignedHeaders vs PutObjectRequest
            String signedHeadersParam = queryParams.getFirst("X-Amz-SignedHeaders");
            assertThat(signedHeadersParam).contains("host");
            assertThat(signedHeadersParam).contains("content-type");
            assertThat(signedHeadersParam).contains("content-length");
            assertThat(result.signedHeaders()).containsEntry("content-type", "video/mp4");
            assertThat(result.signedHeaders()).containsEntry("content-length", "5242880");
            assertThat(result.signedHeaders()).containsKey("host");

            assertThat(result.expiresAt())
                    .isAfterOrEqualTo(before.plus(Duration.ofMinutes(9)))
                    .isBeforeOrEqualTo(after.plus(Duration.ofMinutes(11)));

            // Must never expose signed query URL in toString logs
            assertThat(result.toString()).doesNotContain("X-Amz-Signature");
        }
    }

    @Test
    void translatesHeadObjectAndDeleteObjectMetadataAndAwsExceptions() {
        S3StorageProperties props = configuredProperties(null, false);
        S3Client s3Client = mock(S3Client.class);
        AwsS3StorageAdapter adapter = new AwsS3StorageAdapter(
                props,
                fixedProvider(s3Client),
                emptyProvider()
        );

        String key = "channels/1/videos/2/original/source.mp4";
        Instant modified = Instant.now();
        when(s3Client.headObject(any(HeadObjectRequest.class))).thenReturn(
                HeadObjectResponse.builder()
                        .contentLength(1048576L)
                        .contentType("video/mp4")
                        .eTag("\"abc123\"")
                        .lastModified(modified)
                        .build()
        );

        StoredObjectMetadata metadata = adapter.headObject(null, key);
        assertThat(metadata.bucket()).isEqualTo("streamsphere-media-test");
        assertThat(metadata.key()).isEqualTo(key);
        assertThat(metadata.contentLengthBytes()).isEqualTo(1048576L);
        assertThat(metadata.contentType()).isEqualTo("video/mp4");
        assertThat(metadata.eTag()).isEqualTo("\"abc123\"");
        assertThat(metadata.lastModified()).isEqualTo(modified);

        // NoSuchKeyException -> OBJECT_NOT_FOUND
        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().message("Missing").build());
        assertThatThrownBy(() -> adapter.headObject(null, key))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.OBJECT_NOT_FOUND);

        // S3 403 -> ACCESS_DENIED
        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(403).message("Forbidden").build());
        assertThatThrownBy(() -> adapter.headObject(null, key))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.ACCESS_DENIED);

        // Timeout -> TIMEOUT
        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(ApiCallAttemptTimeoutException.create(15_000L));
        assertThatThrownBy(() -> adapter.headObject(null, key))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.TIMEOUT);

        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(SdkClientException.builder().cause(new SocketTimeoutException("read timed out")).build());
        assertThatThrownBy(() -> adapter.headObject(null, key))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.TIMEOUT);

        // 500 -> SERVICE_ERROR
        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("Internal Error").build());
        assertThatThrownBy(() -> adapter.headObject(null, key))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.SERVICE_ERROR);

        adapter.deleteObject(null, key);
        verify(s3Client).deleteObject(Mockito.argThat((DeleteObjectRequest req) ->
                "streamsphere-media-test".equals(req.bucket()) && key.equals(req.key())));
    }

    @Test
    void initiatesMultipartUploadAndValidatesPresignedPartUrls() {
        S3StorageProperties props = configuredProperties(URI.create("http://localhost:4566"), true);
        S3Client s3Client = mock(S3Client.class);
        String key = "channels/" + UUID.randomUUID() + "/videos/" + UUID.randomUUID() + "/original/source.mp4";

        when(s3Client.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CreateMultipartUploadResponse.builder().uploadId("  s3-upload-id-xyz  ").build());

        try (S3Presigner presigner = S3Presigner.builder()
                .region(Region.of(props.region()))
                .endpointOverride(props.endpointOverride())
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("test-access-key", "test-secret-key")
                ))
                .build()) {

            AwsS3StorageAdapter adapter = new AwsS3StorageAdapter(
                    props,
                    fixedProvider(s3Client),
                    fixedProvider(presigner)
            );

            String uploadId = adapter.initiateMultipartUpload(new InitiateMultipartCommand(null, key, "video/mp4"));
            assertThat(uploadId).isEqualTo("s3-upload-id-xyz");
            verify(s3Client).createMultipartUpload(Mockito.argThat((CreateMultipartUploadRequest req) ->
                    "streamsphere-media-test".equals(req.bucket())
                            && key.equals(req.key())
                            && "video/mp4".equals(req.contentType())));

            PresignedUploadResult partResult = adapter.generatePresignedPartUrl(
                    new PresignPartCommand(null, key, uploadId, 3, 10_485_760L, Duration.ofMinutes(15))
            );
            var queryParams = UriComponentsBuilder.fromUri(partResult.uploadUrl()).build().getQueryParams();
            assertThat(partResult.uploadUrl().getPath()).isEqualTo("/" + props.bucket() + "/" + key);
            assertThat(queryParams.getFirst("partNumber")).isEqualTo("3");
            assertThat(queryParams.getFirst("uploadId")).isEqualTo("s3-upload-id-xyz");
            assertThat(queryParams.getFirst("X-Amz-Expires")).isEqualTo("900");
            assertThat(queryParams.getFirst("X-Amz-SignedHeaders")).contains("content-length", "host");
            assertThat(partResult.signedHeaders()).containsEntry("content-length", "10485760");
            assertThat(partResult.toString()).doesNotContain("X-Amz-Signature");

            // Invalid part numbers and content length rejected
            assertThatThrownBy(() -> adapter.generatePresignedPartUrl(
                    new PresignPartCommand(null, key, uploadId, 0, 1024L, null)
            )).isInstanceOf(StorageException.class).extracting("errorCode").isEqualTo(StorageException.ErrorCode.INVALID_INPUT);

            assertThatThrownBy(() -> adapter.generatePresignedPartUrl(
                    new PresignPartCommand(null, key, uploadId, 10_001, 1024L, null)
            )).isInstanceOf(StorageException.class).extracting("errorCode").isEqualTo(StorageException.ErrorCode.INVALID_INPUT);

            assertThatThrownBy(() -> adapter.generatePresignedPartUrl(
                    new PresignPartCommand(null, key, uploadId, 1, 0L, null)
            )).isInstanceOf(StorageException.class).extracting("errorCode").isEqualTo(StorageException.ErrorCode.INVALID_INPUT);
        }
    }

    @Test
    void listsAllPaginatedPartsOverThousandSortsAscendingNormalizesETagsAndRejectsMalformedPagination() {
        S3StorageProperties props = configuredProperties(null, false);
        S3Client s3Client = mock(S3Client.class);
        AwsS3StorageAdapter adapter = new AwsS3StorageAdapter(props, fixedProvider(s3Client), emptyProvider());

        String key = "channels/1/videos/2/original/source.mp4";
        String uploadId = "upload-paginated";

        List<Part> page1Parts = new ArrayList<>();
        for (int i = 1000; i >= 1; i--) { // reverse order inside page to test global sort
            page1Parts.add(Part.builder()
                    .partNumber(i)
                    .size(10_485_760L)
                    .eTag("\"etag-" + i + "\"")
                    .lastModified(Instant.now())
                    .build());
        }
        List<Part> page2Parts = new ArrayList<>();
        for (int i = 1001; i <= 1250; i++) {
            page2Parts.add(Part.builder()
                    .partNumber(i)
                    .size(i == 1250 ? 2_097_152L : 10_485_760L)
                    .eTag("  \"etag-" + i + "\"  ")
                    .lastModified(Instant.now())
                    .build());
        }

        when(s3Client.listParts(any(ListPartsRequest.class))).thenAnswer(invocation -> {
            ListPartsRequest req = invocation.getArgument(0);
            if (req.partNumberMarker() == null) {
                return ListPartsResponse.builder()
                        .parts(page1Parts)
                        .isTruncated(true)
                        .nextPartNumberMarker(1000)
                        .build();
            }
            if (Integer.valueOf(1000).equals(req.partNumberMarker())) {
                return ListPartsResponse.builder()
                        .parts(page2Parts)
                        .isTruncated(false)
                        .build();
            }
            throw new IllegalStateException("Unexpected marker: " + req.partNumberMarker());
        });

        ListPartsResult result = adapter.listParts(null, key, uploadId);
        assertThat(result.parts()).hasSize(1250);
        assertThat(result.parts().getFirst()).extracting(ListedUploadPart::partNumber, ListedUploadPart::eTag)
                .containsExactly(1, "etag-1");
        assertThat(result.parts().getLast()).extracting(ListedUploadPart::partNumber, ListedUploadPart::eTag, ListedUploadPart::sizeBytes)
                .containsExactly(1250, "etag-1250", 2_097_152L);

        ArgumentCaptor<ListPartsRequest> reqCaptor = ArgumentCaptor.forClass(ListPartsRequest.class);
        verify(s3Client, Mockito.times(2)).listParts(reqCaptor.capture());
        assertThat(reqCaptor.getAllValues().get(0).partNumberMarker()).isNull();
        assertThat(reqCaptor.getAllValues().get(1).partNumberMarker()).isEqualTo(1000);

        // Truncated page missing nextPartNumberMarker rejected
        when(s3Client.listParts(any(ListPartsRequest.class)))
                .thenReturn(ListPartsResponse.builder().parts(List.of()).isTruncated(true).build());
        assertThatThrownBy(() -> adapter.listParts(null, key, uploadId))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.SERVICE_ERROR);

        // Non-advancing marker rejected
        when(s3Client.listParts(any(ListPartsRequest.class))).thenAnswer(invocation -> {
            ListPartsRequest req = invocation.getArgument(0);
            return ListPartsResponse.builder()
                    .parts(Collections.emptyList())
                    .isTruncated(true)
                    .nextPartNumberMarker(req.partNumberMarker() == null ? 500 : 500)
                    .build();
        });
        assertThatThrownBy(() -> adapter.listParts(null, key, uploadId))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.SERVICE_ERROR);
    }

    @Test
    void completesInAscendingOrderTranslatesNoSuchUploadAndMakesAbortIdempotent() {
        S3StorageProperties props = configuredProperties(null, false);
        S3Client s3Client = mock(S3Client.class);
        AwsS3StorageAdapter adapter = new AwsS3StorageAdapter(props, fixedProvider(s3Client), emptyProvider());

        String key = "channels/1/videos/2/original/source.mp4";
        String uploadId = "upload-complete-id";

        when(s3Client.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
                .thenReturn(CompleteMultipartUploadResponse.builder().eTag("\"final-etag\"").build());

        adapter.completeMultipartUpload(new CompleteMultipartCommand(
                null,
                key,
                uploadId,
                List.of(
                        new CompletedPartSpec(3, "\"etag-3\""),
                        new CompletedPartSpec(1, "etag-1"),
                        new CompletedPartSpec(2, " \"etag-2\" ")
                )
        ));

        ArgumentCaptor<CompleteMultipartUploadRequest> completeCaptor =
                ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);
        verify(s3Client).completeMultipartUpload(completeCaptor.capture());
        List<CompletedPart> sentParts = completeCaptor.getValue().multipartUpload().parts();
        assertThat(sentParts).extracting(CompletedPart::partNumber).containsExactly(1, 2, 3);
        assertThat(sentParts).extracting(CompletedPart::eTag).containsExactly("etag-1", "etag-2", "etag-3");

        // NoSuchUpload on CompleteMultipartUpload -> distinct UPLOAD_NOT_FOUND
        S3Exception noSuchUpload = (S3Exception) S3Exception.builder()
                .statusCode(404)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("NoSuchUpload").errorMessage("Upload gone").build())
                .build();
        when(s3Client.completeMultipartUpload(any(CompleteMultipartUploadRequest.class))).thenThrow(noSuchUpload);

        assertThatThrownBy(() -> adapter.completeMultipartUpload(new CompleteMultipartCommand(
                null, key, uploadId, List.of(new CompletedPartSpec(1, "etag-1"))
        )))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.UPLOAD_NOT_FOUND);

        // NoSuchUpload on AbortMultipartUpload -> idempotent success
        when(s3Client.abortMultipartUpload(any(AbortMultipartUploadRequest.class))).thenThrow(noSuchUpload);
        adapter.abortMultipartUpload(new AbortMultipartCommand(null, key, uploadId));

        // Normal abort succeeds
        Mockito.reset(s3Client);
        when(s3Client.abortMultipartUpload(any(AbortMultipartUploadRequest.class)))
                .thenReturn(AbortMultipartUploadResponse.builder().build());
        adapter.abortMultipartUpload(new AbortMultipartCommand(null, key, uploadId));

        // Timeout and 500 on AbortMultipartUpload translate cleanly (not treated as idempotent success)
        when(s3Client.abortMultipartUpload(any(AbortMultipartUploadRequest.class)))
                .thenThrow(ApiCallAttemptTimeoutException.create(15_000L));
        assertThatThrownBy(() -> adapter.abortMultipartUpload(new AbortMultipartCommand(null, key, uploadId)))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.TIMEOUT);

        when(s3Client.abortMultipartUpload(any(AbortMultipartUploadRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("S3 Internal Error").build());
        assertThatThrownBy(() -> adapter.abortMultipartUpload(new AbortMultipartCommand(null, key, uploadId)))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.SERVICE_ERROR);
    }

    @Test
    void downloadsToLocalFileUploadsLocalFileWithMetadataAndTranslatesErrors(@TempDir Path tempDir) throws Exception {
        S3StorageProperties props = configuredProperties(null, false);
        S3Client s3Client = mock(S3Client.class);
        AwsS3StorageAdapter adapter = new AwsS3StorageAdapter(props, fixedProvider(s3Client), emptyProvider());

        String sourceKey = "channels/1/videos/2/original/source.mp4";
        byte[] payload = "binary-video-bytes-for-worker".getBytes(StandardCharsets.UTF_8);
        Instant modified = Instant.now();

        ResponseInputStream<GetObjectResponse> responseStream = new ResponseInputStream<>(
                GetObjectResponse.builder()
                        .contentLength((long) payload.length)
                        .contentType("video/mp4")
                        .eTag("\"dl-etag\"")
                        .lastModified(modified)
                        .build(),
                AbortableInputStream.create(new ByteArrayInputStream(payload))
        );
        when(s3Client.getObject(any(GetObjectRequest.class))).thenReturn(responseStream);

        Path downloadedFile = tempDir.resolve("input/source.mp4");
        StoredObjectMetadata downloadMeta = adapter.downloadToFile(new DownloadObjectCommand(null, sourceKey, downloadedFile));
        assertThat(Files.readAllBytes(downloadedFile)).isEqualTo(payload);
        assertThat(downloadMeta.contentLengthBytes()).isEqualTo(payload.length);
        assertThat(downloadMeta.contentType()).isEqualTo("video/mp4");
        assertThat(downloadMeta.eTag()).isEqualTo("\"dl-etag\"");

        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().message("Missing key").build());
        Path missingDest = tempDir.resolve("input/missing.mp4");
        assertThatThrownBy(() -> adapter.downloadToFile(new DownloadObjectCommand(null, sourceKey, missingDest)))
                .isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.OBJECT_NOT_FOUND);
        assertThat(Files.exists(missingDest)).isFalse();

        // uploadFile uploads regular file with Content-Type, Content-Length, and optional Cache-Control
        Path hlsManifest = tempDir.resolve("output/master.m3u8");
        Files.createDirectories(hlsManifest.getParent());
        Files.writeString(hlsManifest, "#EXTM3U\n#EXT-X-VERSION:3\n");
        String manifestKey = "channels/1/videos/2/hls/job-1/g1-exec-1/master.m3u8";

        when(s3Client.putObject(any(PutObjectRequest.class), eq(hlsManifest)))
                .thenReturn(PutObjectResponse.builder().eTag("\"up-etag\"").build());

        StoredObjectMetadata uploadMeta = adapter.uploadFile(new UploadFileCommand(
                null,
                manifestKey,
                hlsManifest,
                "application/vnd.apple.mpegurl",
                "public, max-age=3600"
        ));
        assertThat(uploadMeta.key()).isEqualTo(manifestKey);
        assertThat(uploadMeta.contentType()).isEqualTo("application/vnd.apple.mpegurl");
        assertThat(uploadMeta.contentLengthBytes()).isEqualTo(Files.size(hlsManifest));
        assertThat(uploadMeta.eTag()).isEqualTo("\"up-etag\"");

        ArgumentCaptor<PutObjectRequest> putCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(putCaptor.capture(), eq(hlsManifest));
        assertThat(putCaptor.getValue().bucket()).isEqualTo("streamsphere-media-test");
        assertThat(putCaptor.getValue().key()).isEqualTo(manifestKey);
        assertThat(putCaptor.getValue().contentType()).isEqualTo("application/vnd.apple.mpegurl");
        assertThat(putCaptor.getValue().cacheControl()).isEqualTo("public, max-age=3600");

        // Non-existent source file -> INVALID_INPUT
        assertThatThrownBy(() -> adapter.uploadFile(new UploadFileCommand(
                null, manifestKey, tempDir.resolve("does-not-exist.ts"), "video/mp2t"
        ))).isInstanceOf(StorageException.class)
                .extracting("errorCode")
                .isEqualTo(StorageException.ErrorCode.INVALID_INPUT);
    }

    private static S3StorageProperties configuredProperties(URI endpointOverride, boolean pathStyle) {
        return new S3StorageProperties(
                "streamsphere-media-test",
                "us-east-1",
                endpointOverride,
                pathStyle,
                Duration.ofMinutes(10),
                2L * 1024 * 1024 * 1024,
                10L * 1024 * 1024,
                100L * 1024 * 1024,
                10L * 1024 * 1024,
                List.of("video/mp4", "video/webm", "video/quicktime"),
                List.of("image/jpeg", "image/png", "image/webp"),
                Duration.ofSeconds(5),
                Duration.ofSeconds(15),
                Duration.ofSeconds(15),
                Duration.ofSeconds(30)
        );
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> fixedProvider(T instance) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(instance);
        return provider;
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> emptyProvider() {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return provider;
    }
}
