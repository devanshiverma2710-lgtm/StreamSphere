package com.streamsphere.backend.video;

import com.streamsphere.backend.auth.infrastructure.RefreshTokenRepository;
import com.streamsphere.backend.auth.infrastructure.UserCredentialRepository;
import com.streamsphere.backend.auth.infrastructure.UserRoleRepository;
import com.streamsphere.backend.auth.security.JwtTokenService;
import com.streamsphere.backend.channel.domain.Channel;
import com.streamsphere.backend.channel.infrastructure.ChannelRepository;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import com.streamsphere.backend.video.application.AbortMultipartCommand;
import com.streamsphere.backend.video.application.CompleteMultipartCommand;
import com.streamsphere.backend.video.application.CompletedPartSpec;
import com.streamsphere.backend.video.application.InitiateMultipartCommand;
import com.streamsphere.backend.video.application.ListPartsResult;
import com.streamsphere.backend.video.application.ListedUploadPart;
import com.streamsphere.backend.video.application.MultipartUploadReconciliationService;
import com.streamsphere.backend.video.application.MultipartUploadTxService;
import com.streamsphere.backend.video.application.PresignPartCommand;
import com.streamsphere.backend.video.application.PresignPutCommand;
import com.streamsphere.backend.video.application.PresignedUploadResult;
import com.streamsphere.backend.video.application.S3StoragePort;
import com.streamsphere.backend.video.application.StorageException;
import com.streamsphere.backend.video.application.StoredObjectMetadata;
import com.streamsphere.backend.video.domain.Video;
import com.streamsphere.backend.video.domain.VideoAsset;
import com.streamsphere.backend.video.domain.VideoAssetStatus;
import com.streamsphere.backend.video.domain.VideoAssetType;
import com.streamsphere.backend.video.domain.VideoProcessingStatus;
import com.streamsphere.backend.video.domain.VideoUploadSession;
import com.streamsphere.backend.video.domain.VideoUploadSessionStatus;
import com.streamsphere.backend.video.domain.VideoVisibility;
import com.streamsphere.backend.video.infrastructure.VideoAssetRepository;
import com.streamsphere.backend.video.infrastructure.VideoRepository;
import com.streamsphere.backend.video.infrastructure.VideoUploadSessionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static com.streamsphere.backend.auth.domain.RoleName.CREATOR;
import static com.streamsphere.backend.auth.domain.RoleName.VIEWER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "streamsphere.storage.s3.bucket=streamsphere-media-test",
        "streamsphere.storage.s3.region=us-east-1",
        "streamsphere.storage.s3.multipart-threshold-bytes=10485760",
        "streamsphere.storage.s3.multipart-part-size-bytes=5242880",
        "streamsphere.storage.s3.max-video-upload-bytes=524288000",
        "streamsphere.storage.multipart.max-active-sessions-per-user=2",
        "streamsphere.storage.multipart.completion-lease-duration=PT30S",
        "streamsphere.storage.multipart.stale-initiating-threshold=PT2M",
        "streamsphere.storage.multipart.stale-aborting-threshold=PT0S"
})
class VideoMultipartUploadIntegrationTest {

    private static final String TEST_BUCKET = "streamsphere-media-test";
    private static final long THRESHOLD_BYTES = 10_485_760L; // 10 MiB
    private static final long PART_SIZE_BYTES = 5_242_880L; // 5 MiB
    private static final long MAX_VIDEO_BYTES = 524_288_000L; // 500 MiB

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private S3StoragePort s3StoragePort;

    @MockitoSpyBean
    private MultipartUploadTxService txServiceSpy;

    @Autowired
    private MultipartUploadReconciliationService reconciliationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ChannelRepository channelRepository;

    @Autowired
    private VideoRepository videoRepository;

    @Autowired
    private VideoAssetRepository videoAssetRepository;

    @Autowired
    private VideoUploadSessionRepository sessionRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        cleanDatabase();
    }

    @AfterEach
    void cleanDatabase() {
        sessionRepository.deleteAllInBatch();
        videoAssetRepository.deleteAllInBatch();
        videoRepository.deleteAllInBatch();
        channelRepository.deleteAllInBatch();
        refreshTokenRepository.deleteAllInBatch();
        userRoleRepository.deleteAllInBatch();
        userCredentialRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void enforcesAuthenticationOwnershipSuspendedUsersAndActiveSessionQuota() throws Exception {
        UUID randomId = UUID.randomUUID();
        mockMvc.perform(post("/api/v1/videos/multipart-uploads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Unauthenticated",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d
                                }
                                """.formatted(randomId, THRESHOLD_BYTES + 1L)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/part-urls", randomId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partNumbers\":[1]}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/videos/{videoId}/multipart-upload/parts", randomId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", randomId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/abort", randomId))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(s3StoragePort);

        User alice = createUser("mp-alice@example.com", "Alice", UserStatus.ACTIVE);
        User bob = createUser("mp-bob@example.com", "Bob", UserStatus.ACTIVE);
        Channel aliceChannel = createChannel(alice, "Alice Multipart", "alice_multipart");
        String aliceJwt = generateJwt(alice);
        String bobJwt = generateJwt(bob);

        when(s3StoragePort.initiateMultipartUpload(any(InitiateMultipartCommand.class)))
                .thenReturn("s3-u-1", "s3-u-2", "s3-u-3");

        // Initiation #1 and #2 succeed up to maxActiveSessionsPerUser = 2
        UUID video1 = initiateMultipart(aliceJwt, aliceChannel.getId(), 12_582_912L).get("videoId")
                .asString().transform(UUID::fromString);
        initiateMultipart(aliceJwt, aliceChannel.getId(), 12_582_912L);

        // Initiation #3 hits active quota -> 429
        mockMvc.perform(post("/api/v1/videos/multipart-uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Over Quota",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d
                                }
                                """.formatted(aliceChannel.getId(), 12_582_912L)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ACTIVE_UPLOAD_SESSION_LIMIT_EXCEEDED"));

        // Another user cannot initiate on Alice's channel or access Alice's upload session
        mockMvc.perform(post("/api/v1/videos/multipart-uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Hijack Channel",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d
                                }
                                """.formatted(aliceChannel.getId(), 12_582_912L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CHANNEL_OWNERSHIP_REQUIRED"));

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/part-urls", video1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partNumbers\":[1]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VIDEO_OWNERSHIP_REQUIRED"));

        mockMvc.perform(get("/api/v1/videos/{videoId}/multipart-upload/parts", video1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VIDEO_OWNERSHIP_REQUIRED"));

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", video1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VIDEO_OWNERSHIP_REQUIRED"));

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/abort", video1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VIDEO_OWNERSHIP_REQUIRED"));

        // Abort frees quota even if S3 times out (ABORTING excluded from active quota)
        doThrow(new StorageException(StorageException.ErrorCode.TIMEOUT, "S3 timeout"))
                .when(s3StoragePort).abortMultipartUpload(any(AbortMultipartCommand.class));
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/abort", video1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceJwt))
                .andExpect(status().isGatewayTimeout());

        // Now Alice can initiate #3
        initiateMultipart(aliceJwt, aliceChannel.getId(), 12_582_912L);

        // Suspended user rejected on multipart endpoints
        alice.setStatus(UserStatus.SUSPENDED);
        userRepository.saveAndFlush(alice);
        mockMvc.perform(get("/api/v1/videos/{videoId}/multipart-upload/parts", video1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void enforcesSinglePutAndMultipartThresholdBoundariesAndServerDerivedMetadata() throws Exception {
        User alice = createUser("mp-boundary@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Boundary Channel", "boundary_channel");
        String jwt = generateJwt(alice);

        when(s3StoragePort.generatePresignedPutUrl(any(PresignPutCommand.class)))
                .thenReturn(new PresignedUploadResult(
                        URI.create("https://s3.example.test/single-put-boundary"),
                        Map.of("content-type", "video/mp4"),
                        Instant.now().plus(10, ChronoUnit.MINUTES)
                ));
        when(s3StoragePort.initiateMultipartUpload(any(InitiateMultipartCommand.class)))
                .thenReturn("upload-above-threshold", "upload-max-bytes");

        // 1. Exactly multipartThresholdBytes -> allowed on single-PUT, rejected on multipart
        mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Exact Threshold Single Put",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d
                                }
                                """.formatted(channel.getId(), THRESHOLD_BYTES)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.processingStatus").value("PENDING_UPLOAD"));

        mockMvc.perform(post("/api/v1/videos/multipart-uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Exact Threshold Multipart Rejected",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d
                                }
                                """.formatted(channel.getId(), THRESHOLD_BYTES)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILE_BELOW_MULTIPART_THRESHOLD"));

        // 2. One byte above multipartThresholdBytes -> rejected on single-PUT with FILE_REQUIRES_MULTIPART,
        //    succeeds on multipart with expectedPartCount = 3 (5 MiB + 5 MiB + 1 B)
        mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Above Threshold Single Put Rejected",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d
                                }
                                """.formatted(channel.getId(), THRESHOLD_BYTES + 1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILE_REQUIRES_MULTIPART"));

        JsonNode aboveThresholdResp = initiateMultipart(jwt, channel.getId(), THRESHOLD_BYTES + 1L);
        assertThat(aboveThresholdResp.get("sessionStatus").asString()).isEqualTo("ACTIVE");
        assertThat(aboveThresholdResp.get("partSizeBytes").asLong()).isEqualTo(PART_SIZE_BYTES);
        assertThat(aboveThresholdResp.get("expectedPartCount").asInt()).isEqualTo(3);

        // 3. maxVideoUploadBytes succeeds on multipart (500 MiB / 5 MiB = 100 parts); max+1 fails on both
        JsonNode maxBytesResp = initiateMultipart(jwt, channel.getId(), MAX_VIDEO_BYTES);
        assertThat(maxBytesResp.get("expectedPartCount").asInt()).isEqualTo(100);

        mockMvc.perform(post("/api/v1/videos/multipart-uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Over Max",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d
                                }
                                """.formatted(channel.getId(), MAX_VIDEO_BYTES + 1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FILE_SIZE"));
    }

    @Test
    void validatesBatchedPartUrlsExpectedLengthsAndSessionStateRestrictions() throws Exception {
        User alice = createUser("mp-urls@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "URL Channel", "url_channel");
        String jwt = generateJwt(alice);

        // 55 parts total: 54 * 5 MiB + 1_048_576 bytes final part
        long fileSize = (54L * PART_SIZE_BYTES) + 1_048_576L;
        when(s3StoragePort.initiateMultipartUpload(any(InitiateMultipartCommand.class))).thenReturn("s3-batch-upload");
        JsonNode init = initiateMultipart(jwt, channel.getId(), fileSize);
        UUID videoId = UUID.fromString(init.get("videoId").asString());
        UUID sessionId = UUID.fromString(init.get("sessionId").asString());
        assertThat(init.get("expectedPartCount").asInt()).isEqualTo(55);

        when(s3StoragePort.generatePresignedPartUrl(any(PresignPartCommand.class))).thenAnswer(inv -> {
            PresignPartCommand cmd = inv.getArgument(0);
            return new PresignedUploadResult(
                    URI.create("https://s3.example.test/part-" + cmd.partNumber()),
                    Map.of("content-length", String.valueOf(cmd.partSizeBytes())),
                    Instant.now().plus(10, ChronoUnit.MINUTES)
            );
        });

        // Batch of 51 parts rejected
        List<Integer> fiftyOneParts = IntStream.rangeClosed(1, 51).boxed().toList();
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/part-urls", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(Map.of("partNumbers", fiftyOneParts))))
                .andExpect(status().isBadRequest());

        // Invalid part numbers (0 or > 55) rejected
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/part-urls", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partNumbers\":[56]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PART_NUMBER"));

        // Valid batch including part 1 (5 MiB) and final part 55 (1 MiB) + up to 50 parts
        List<Integer> validBatch = new ArrayList<>(IntStream.rangeClosed(1, 49).boxed().toList());
        validBatch.add(55);
        MvcResult batchResult = mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/part-urls", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(Map.of("partNumbers", validBatch))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parts.length()").value(50))
                .andExpect(jsonPath("$.parts[0].partNumber").value(1))
                .andExpect(jsonPath("$.parts[0].expectedContentLengthBytes").value(PART_SIZE_BYTES))
                .andExpect(jsonPath("$.parts[49].partNumber").value(55))
                .andExpect(jsonPath("$.parts[49].expectedContentLengthBytes").value(1_048_576L))
                .andReturn();

        assertThat(batchResult.getResponse().getContentAsString()).contains("https://s3.example.test/part-55");

        // Block part URLs while COMPLETING
        jdbcTemplate.update("""
                UPDATE video_upload_sessions
                SET status = 'COMPLETING',
                    completion_attempt_id = ?,
                    completion_lease_expires_at = ?
                WHERE id = ?
                """, UUID.randomUUID(), Timestamp.from(Instant.now().plusSeconds(60)), sessionId);

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/part-urls", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partNumbers\":[2]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_UPLOAD_STATE"));

        // Block part URLs on expired ACTIVE session
        jdbcTemplate.update("""
                UPDATE video_upload_sessions
                SET status = 'ACTIVE',
                    completion_attempt_id = NULL,
                    completion_lease_expires_at = NULL,
                    expires_at = ?
                WHERE id = ?
                """, Timestamp.from(Instant.now().minusSeconds(60)), sessionId);

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/part-urls", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partNumbers\":[2]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UPLOAD_SESSION_EXPIRED"));
    }

    @Test
    void reconcilesPartsAndPreservesExactAuthoritativeS3ETagsWithoutLowercasing() throws Exception {
        User alice = createUser("mp-etag@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "ETag Channel", "etag_channel");
        String jwt = generateJwt(alice);

        // 3 parts: 5 MiB + 5 MiB + 2_097_152 bytes = 12_582_912 bytes
        long fileSize = (2L * PART_SIZE_BYTES) + 2_097_152L;
        when(s3StoragePort.initiateMultipartUpload(any(InitiateMultipartCommand.class))).thenReturn("s3-etag-upload");
        JsonNode init = initiateMultipart(jwt, channel.getId(), fileSize);
        UUID videoId = UUID.fromString(init.get("videoId").asString());
        UUID sessionId = UUID.fromString(init.get("sessionId").asString());
        String key = videoAssetRepository.findAll().getFirst().getStorageKey();

        List<ListedUploadPart> s3Parts = List.of(
                new ListedUploadPart(1, "\"OpaqueTag-AbCd-1\"", PART_SIZE_BYTES, Instant.now()),
                new ListedUploadPart(2, "OpaqueTag-EfGh-2", PART_SIZE_BYTES, Instant.now()),
                new ListedUploadPart(3, "\"OpaqueTag-IjKl-3\"", 2_097_152L, Instant.now())
        );
        when(s3StoragePort.listParts(TEST_BUCKET, key, "s3-etag-upload"))
                .thenReturn(new ListPartsResult(s3Parts));

        // GET /parts returns authoritative S3 list
        mockMvc.perform(get("/api/v1/videos/{videoId}/multipart-upload/parts", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uploadedParts.length()").value(3))
                .andExpect(jsonPath("$.uploadedParts[0].eTag").value("\"OpaqueTag-AbCd-1\""))
                .andExpect(jsonPath("$.uploadedParts[1].eTag").value("OpaqueTag-EfGh-2"));

        // Case-mismatch browser ETag rejected (opaque ETags are NOT lowercased) -> safely reverts COMPLETING -> ACTIVE
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "parts": [
                                    {"partNumber": 1, "eTag": "opaquetag-abcd-1"},
                                    {"partNumber": 2, "eTag": "OpaqueTag-EfGh-2"},
                                    {"partNumber": 3, "eTag": "OpaqueTag-IjKl-3"}
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ETAG_MISMATCH"));

        assertThat(sessionRepository.findById(sessionId).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.ACTIVE);

        // Quoted/unquoted representation variations match when case matches,
        // and backend passes S3's exact authoritative ETag values (NOT browser's strings) to completeMultipartUpload
        when(s3StoragePort.headObject(TEST_BUCKET, key)).thenReturn(
                new StoredObjectMetadata(TEST_BUCKET, key, fileSize, "video/mp4", "\"final-etag\"", Instant.now())
        );

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "parts": [
                                    {"partNumber": 1, "eTag": "OpaqueTag-AbCd-1"},
                                    {"partNumber": 2, "eTag": "\\"OpaqueTag-EfGh-2\\""},
                                    {"partNumber": 3, "eTag": "OpaqueTag-IjKl-3"}
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.processingStatus").value("UPLOADED"))
                .andExpect(jsonPath("$.assetStatus").value("READY"))
                .andExpect(jsonPath("$.fileSizeBytes").value(fileSize));

        ArgumentCaptor<CompleteMultipartCommand> completeCaptor = ArgumentCaptor.forClass(CompleteMultipartCommand.class);
        verify(s3StoragePort).completeMultipartUpload(completeCaptor.capture());
        assertThat(completeCaptor.getValue().parts())
                .extracting(CompletedPartSpec::eTag)
                .containsExactly("\"OpaqueTag-AbCd-1\"", "OpaqueTag-EfGh-2", "\"OpaqueTag-IjKl-3\"");

        // Duplicate completion is idempotent without invoking S3 again
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionStatus").value("COMPLETED"));
        verify(s3StoragePort, times(1)).completeMultipartUpload(any());
    }

    @Test
    void rejectsMissingPartsAndInvalidPartSizesBeforeCompletion() throws Exception {
        User alice = createUser("mp-parts-invalid@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Parts Check", "parts_check");
        String jwt = generateJwt(alice);

        long fileSize = (2L * PART_SIZE_BYTES) + 1_048_576L; // 3 parts
        when(s3StoragePort.initiateMultipartUpload(any(InitiateMultipartCommand.class))).thenReturn("s3-missing-parts");
        JsonNode init = initiateMultipart(jwt, channel.getId(), fileSize);
        UUID videoId = UUID.fromString(init.get("videoId").asString());
        UUID sessionId = UUID.fromString(init.get("sessionId").asString());
        String key = videoAssetRepository.findAll().getFirst().getStorageKey();

        // Missing part 3
        when(s3StoragePort.listParts(TEST_BUCKET, key, "s3-missing-parts"))
                .thenReturn(new ListPartsResult(List.of(
                        new ListedUploadPart(1, "e1", PART_SIZE_BYTES, Instant.now()),
                        new ListedUploadPart(2, "e2", PART_SIZE_BYTES, Instant.now())
                )));
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INCOMPLETE_MULTIPART_PARTS"));
        assertThat(sessionRepository.findById(sessionId).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.ACTIVE);

        // Wrong final part size
        when(s3StoragePort.listParts(TEST_BUCKET, key, "s3-missing-parts"))
                .thenReturn(new ListPartsResult(List.of(
                        new ListedUploadPart(1, "e1", PART_SIZE_BYTES, Instant.now()),
                        new ListedUploadPart(2, "e2", PART_SIZE_BYTES, Instant.now()),
                        new ListedUploadPart(3, "e3", 512_000L, Instant.now())
                )));
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PART_SIZE"));

        verify(s3StoragePort, times(0)).completeMultipartUpload(any());
    }

    @Test
    void enforcesConcurrentCompletionLockingAmbiguousTimeoutRecoveryAndStaleAttemptFencing() throws Exception {
        User alice = createUser("mp-fence@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Fencing Channel", "fencing_channel");
        String jwt = generateJwt(alice);

        long fileSize = (2L * PART_SIZE_BYTES) + 1_048_576L;
        when(s3StoragePort.initiateMultipartUpload(any(InitiateMultipartCommand.class))).thenReturn("s3-fence-1", "s3-fence-2");

        // --- Scenario A: Active COMPLETING blocks concurrent complete and abort; TIMEOUT preserves COMPLETING;
        //     expired lease recovery checks HeadObject first and finalizes COMPLETED ---
        JsonNode initA = initiateMultipart(jwt, channel.getId(), fileSize);
        UUID videoA = UUID.fromString(initA.get("videoId").asString());
        UUID sessionA = UUID.fromString(initA.get("sessionId").asString());
        String keyA = videoAssetRepository.findById(UUID.fromString(initA.get("assetId").asString())).orElseThrow().getStorageKey();

        List<ListedUploadPart> validPartsA = List.of(
                new ListedUploadPart(1, "e1", PART_SIZE_BYTES, Instant.now()),
                new ListedUploadPart(2, "e2", PART_SIZE_BYTES, Instant.now()),
                new ListedUploadPart(3, "e3", 1_048_576L, Instant.now())
        );

        CountDownLatch enteredCompleteS3 = new CountDownLatch(1);
        CountDownLatch releaseCompleteS3 = new CountDownLatch(1);
        when(s3StoragePort.listParts(TEST_BUCKET, keyA, "s3-fence-1")).thenReturn(new ListPartsResult(validPartsA));
        Mockito.doAnswer(inv -> {
            enteredCompleteS3.countDown();
            releaseCompleteS3.await(5, TimeUnit.SECONDS);
            throw new StorageException(StorageException.ErrorCode.TIMEOUT, "S3 timeout on complete");
        }).when(s3StoragePort).completeMultipartUpload(Mockito.argThat(cmd -> "s3-fence-1".equals(cmd.uploadId())));

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<Integer> attempt1 = executor.submit(() ->
                    mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoA)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                            .andReturn().getResponse().getStatus()
            );

            assertThat(enteredCompleteS3.await(5, TimeUnit.SECONDS)).isTrue();

            // Concurrent complete and abort both rejected while lease is active
            mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoA)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("COMPLETION_IN_PROGRESS"));

            mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/abort", videoA)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("COMPLETION_IN_PROGRESS"));

            releaseCompleteS3.countDown();
            assertThat(attempt1.get()).isEqualTo(504);
        }

        // Ambiguous timeout MUST keep session in COMPLETING (NOT ACTIVE!)
        VideoUploadSession afterTimeout = sessionRepository.findById(sessionA).orElseThrow();
        assertThat(afterTimeout.getStatus()).isEqualTo(VideoUploadSessionStatus.COMPLETING);
        assertThat(afterTimeout.getCompletionAttemptId()).isNotNull();

        // Simulate lease expiration; S3 actually completed in background so HeadObject succeeds during takeover
        jdbcTemplate.update(
                "UPDATE video_upload_sessions SET completion_lease_expires_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(120)), sessionA
        );
        when(s3StoragePort.headObject(TEST_BUCKET, keyA)).thenReturn(
                new StoredObjectMetadata(TEST_BUCKET, keyA, fileSize, "video/mp4", "\"final-a\"", Instant.now())
        );

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoA)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.processingStatus").value("UPLOADED"))
                .andExpect(jsonPath("$.assetStatus").value("READY"));

        // --- Scenario B: Stale attempt wakes up after lease takeover and cannot overwrite newer completed state ---
        JsonNode initB = initiateMultipart(jwt, channel.getId(), fileSize);
        UUID videoB = UUID.fromString(initB.get("videoId").asString());
        UUID sessionB = UUID.fromString(initB.get("sessionId").asString());
        String keyB = videoAssetRepository.findById(UUID.fromString(initB.get("assetId").asString())).orElseThrow().getStorageKey();

        List<ListedUploadPart> validPartsB = List.of(
                new ListedUploadPart(1, "eb1", PART_SIZE_BYTES, Instant.now()),
                new ListedUploadPart(2, "eb2", PART_SIZE_BYTES, Instant.now()),
                new ListedUploadPart(3, "eb3", 1_048_576L, Instant.now())
        );
        when(s3StoragePort.listParts(TEST_BUCKET, keyB, "s3-fence-2")).thenReturn(new ListPartsResult(validPartsB));
        when(s3StoragePort.headObject(TEST_BUCKET, keyB)).thenReturn(
                new StoredObjectMetadata(TEST_BUCKET, keyB, fileSize, "video/mp4", "\"final-b\"", Instant.now())
        );

        CountDownLatch staleEnteredS3Complete = new CountDownLatch(1);
        CountDownLatch staleReleaseS3Complete = new CountDownLatch(1);
        Mockito.doAnswer(inv -> {
            staleEnteredS3Complete.countDown();
            staleReleaseS3Complete.await(5, TimeUnit.SECONDS);
            return null;
        }).when(s3StoragePort).completeMultipartUpload(Mockito.argThat(cmd -> "s3-fence-2".equals(cmd.uploadId())));

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<MvcResult> staleFuture = executor.submit(() ->
                    mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoB)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                            .andReturn()
            );

            assertThat(staleEnteredS3Complete.await(5, TimeUnit.SECONDS)).isTrue();

            // Force lease expiration and let Attempt 2 take over and complete via HeadObject
            jdbcTemplate.update(
                    "UPDATE video_upload_sessions SET completion_lease_expires_at = ? WHERE id = ?",
                    Timestamp.from(Instant.now().minusSeconds(120)), sessionB
            );
            mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoB)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sessionStatus").value("COMPLETED"));

            // Now let stale Attempt 1 return from S3 -> rejected by fenced write with 409 STALE_COMPLETION_ATTEMPT
            staleReleaseS3Complete.countDown();
            MvcResult staleResult = staleFuture.get();
            assertThat(staleResult.getResponse().getStatus()).isEqualTo(409);
            assertThat(staleResult.getResponse().getContentAsString()).contains("STALE_COMPLETION_ATTEMPT");
        }

        assertThat(sessionRepository.findById(sessionB).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.COMPLETED);
    }

    @Test
    void handlesAbortPersistenceTimeoutRetryAndCompensatesWhenDbActivationFails() throws Exception {
        User alice = createUser("mp-abort-compensate@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Abort Channel", "abort_channel");
        String jwt = generateJwt(alice);

        when(s3StoragePort.initiateMultipartUpload(any(InitiateMultipartCommand.class)))
                .thenReturn("s3-abort-retry", "s3-orphan-upload");

        // 1. Abort commits ABORTING before S3 call; timeout keeps ABORTING; retry succeeds and marks ABORTED
        JsonNode init = initiateMultipart(jwt, channel.getId(), 12_582_912L);
        UUID videoId = UUID.fromString(init.get("videoId").asString());
        UUID sessionId = UUID.fromString(init.get("sessionId").asString());
        UUID assetId = UUID.fromString(init.get("assetId").asString());

        doThrow(new StorageException(StorageException.ErrorCode.TIMEOUT, "Abort timeout"))
                .doNothing()
                .when(s3StoragePort).abortMultipartUpload(Mockito.argThat(cmd -> "s3-abort-retry".equals(cmd.uploadId())));

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/abort", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isGatewayTimeout());

        assertThat(sessionRepository.findById(sessionId).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.ABORTING);
        assertThat(videoAssetRepository.findById(assetId).orElseThrow().getStatus())
                .isEqualTo(VideoAssetStatus.PENDING_DELETE);

        // Retry abort -> succeeds and transitions ABORTING -> ABORTED + DELETED
        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/abort", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionStatus").value("ABORTED"))
                .andExpect(jsonPath("$.processingStatus").value("FAILED"))
                .andExpect(jsonPath("$.assetStatus").value("DELETED"));

        // 2. S3 initiation succeeds followed by DB activation failure -> compensating S3 abort + FAILED session
        doThrow(new DataAccessResourceFailureException("Simulated DB failure on Tx 2"))
                .when(txServiceSpy).activateInitiatingSession(any(), any(), eq("s3-orphan-upload"));

        assertThatThrownBy(() -> mockMvc.perform(post("/api/v1/videos/multipart-uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Orphan Compensate",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": 12582912
                                }
                                """.formatted(channel.getId()))))
                .hasCauseInstanceOf(DataAccessResourceFailureException.class);

        verify(s3StoragePort).abortMultipartUpload(Mockito.argThat(cmd -> "s3-orphan-upload".equals(cmd.uploadId())));
        assertThat(sessionRepository.findAll())
                .filteredOn(s -> s.getStatus() == VideoUploadSessionStatus.FAILED)
                .hasSize(1);
    }

    @Test
    void reconcilesStaleInitiatingExpiredActiveStaleAbortingAndStaleCompletingSessions() {
        User alice = createUser("mp-recon@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Reconcile Channel", "reconcile_channel");
        Instant now = Instant.now();

        // 1. Stale INITIATING session (created 10 minutes ago, s3_upload_id NULL) -> FAILED
        VideoUploadSession staleInit = persistRawSession(
                alice, channel, VideoUploadSessionStatus.INITIATING, null,
                now.plus(12, ChronoUnit.HOURS), null, null
        );
        jdbcTemplate.update("UPDATE video_upload_sessions SET created_at = ? WHERE id = ?",
                Timestamp.from(now.minusSeconds(600)), staleInit.getId());

        // 2. Expired ACTIVE session -> S3 Abort + EXPIRED
        VideoUploadSession expiredActive = persistRawSession(
                alice, channel, VideoUploadSessionStatus.ACTIVE, "s3-rec-expired",
                now.minusSeconds(300), null, null
        );

        // 3. Stale ABORTING session -> S3 Abort + ABORTED
        VideoUploadSession staleAborting = persistRawSession(
                alice, channel, VideoUploadSessionStatus.ABORTING, "s3-rec-aborting",
                now.plus(12, ChronoUnit.HOURS), null, null
        );

        // 4. Stale COMPLETING session where S3 ALREADY completed (HeadObject succeeds) -> COMPLETED
        VideoUploadSession staleCompletingDone = persistRawSession(
                alice, channel, VideoUploadSessionStatus.COMPLETING, "s3-rec-comp-done",
                now.plus(12, ChronoUnit.HOURS), UUID.randomUUID(), now.minusSeconds(120)
        );
        String keyDone = videoAssetRepository.findById(staleCompletingDone.getVideoAsset().getId()).orElseThrow().getStorageKey();
        when(s3StoragePort.headObject(TEST_BUCKET, keyDone)).thenReturn(
                new StoredObjectMetadata(TEST_BUCKET, keyDone, 12_582_912L, "video/mp4", "\"done-etag\"", now)
        );

        // 5. Stale COMPLETING session where object NOT finalized yet and parts incomplete -> reverted to ACTIVE
        VideoUploadSession staleCompletingIncomplete = persistRawSession(
                alice, channel, VideoUploadSessionStatus.COMPLETING, "s3-rec-comp-incomplete",
                now.plus(12, ChronoUnit.HOURS), UUID.randomUUID(), now.minusSeconds(120)
        );
        String keyInc = videoAssetRepository.findById(staleCompletingIncomplete.getVideoAsset().getId()).orElseThrow().getStorageKey();
        when(s3StoragePort.headObject(TEST_BUCKET, keyInc))
                .thenThrow(new StorageException(StorageException.ErrorCode.OBJECT_NOT_FOUND, "Not yet finalized"));
        when(s3StoragePort.listParts(TEST_BUCKET, keyInc, "s3-rec-comp-incomplete"))
                .thenReturn(new ListPartsResult(List.of(
                        new ListedUploadPart(1, "p1", PART_SIZE_BYTES, now)
                )));

        doNothing().when(s3StoragePort).abortMultipartUpload(any(AbortMultipartCommand.class));

        MultipartUploadReconciliationService.ReconciliationSummary summary =
                reconciliationService.reconcileStaleSessions(Instant.now());

        assertThat(summary.staleInitiatingFailed()).isEqualTo(1);
        assertThat(summary.expiredActiveCleaned()).isEqualTo(1);
        assertThat(summary.staleAbortingFinalized()).isEqualTo(1);
        assertThat(summary.staleCompletingProcessed()).isEqualTo(1);

        assertThat(sessionRepository.findById(staleInit.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.FAILED);
        assertThat(sessionRepository.findById(expiredActive.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.EXPIRED);
        assertThat(sessionRepository.findById(staleAborting.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.ABORTED);
        assertThat(sessionRepository.findById(staleCompletingDone.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.COMPLETED);
        assertThat(sessionRepository.findById(staleCompletingIncomplete.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.ACTIVE);

        verify(s3StoragePort).abortMultipartUpload(Mockito.argThat(cmd -> "s3-rec-expired".equals(cmd.uploadId())));
        verify(s3StoragePort).abortMultipartUpload(Mockito.argThat(cmd -> "s3-rec-aborting".equals(cmd.uploadId())));
    }

    @Test
    void rechecksOwnershipBeforeS3CompleteAndRecoversStaleCompletingViaListPartsAndNoSuchUpload() throws Exception {
        User alice = createUser("mp-precheck@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Precheck Channel", "precheck_channel");
        String jwt = generateJwt(alice);
        long fileSize = (2L * PART_SIZE_BYTES) + 1_048_576L;
        Instant now = Instant.now();

        // 1. Pre-mutation attempt ownership recheck blocks CompleteMultipartUpload when lease is lost during ListParts
        when(s3StoragePort.initiateMultipartUpload(any(InitiateMultipartCommand.class))).thenReturn("s3-premute");
        JsonNode init = initiateMultipart(jwt, channel.getId(), fileSize);
        UUID videoId = UUID.fromString(init.get("videoId").asString());
        UUID sessionId = UUID.fromString(init.get("sessionId").asString());
        String key = videoAssetRepository.findById(UUID.fromString(init.get("assetId").asString())).orElseThrow().getStorageKey();

        List<ListedUploadPart> completeParts = List.of(
                new ListedUploadPart(1, "e1", PART_SIZE_BYTES, now),
                new ListedUploadPart(2, "e2", PART_SIZE_BYTES, now),
                new ListedUploadPart(3, "e3", 1_048_576L, now)
        );
        when(s3StoragePort.listParts(TEST_BUCKET, key, "s3-premute")).thenAnswer(inv -> {
            // Simulate lease loss / takeover before returning from ListParts
            jdbcTemplate.update(
                    "UPDATE video_upload_sessions SET completion_attempt_id = ? WHERE id = ?",
                    UUID.randomUUID(), sessionId
            );
            return new ListPartsResult(completeParts);
        });

        mockMvc.perform(post("/api/v1/videos/{videoId}/multipart-upload/complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_COMPLETION_ATTEMPT"));

        verify(s3StoragePort, never()).completeMultipartUpload(
                Mockito.argThat(cmd -> "s3-premute".equals(cmd.uploadId()))
        );

        // 2. Stale COMPLETING where HeadObject=404 and ListParts=all parts valid -> CompleteMultipartUpload -> HeadObject -> COMPLETED
        long reconcileFileSize = 12_582_912L; // matches persistRawSession (5 MiB + 5 MiB + 2 MiB)
        List<ListedUploadPart> reconcileCompleteParts = List.of(
                new ListedUploadPart(1, "e1", PART_SIZE_BYTES, now),
                new ListedUploadPart(2, "e2", PART_SIZE_BYTES, now),
                new ListedUploadPart(3, "e3", 2_097_152L, now)
        );
        VideoUploadSession staleOpenComplete = persistRawSession(
                alice, channel, VideoUploadSessionStatus.COMPLETING, "s3-rec-open",
                now.plus(12, ChronoUnit.HOURS), UUID.randomUUID(), now.minusSeconds(120)
        );
        String openKey = videoAssetRepository.findById(staleOpenComplete.getVideoAsset().getId())
                .orElseThrow().getStorageKey();
        when(s3StoragePort.headObject(TEST_BUCKET, openKey))
                .thenThrow(new StorageException(StorageException.ErrorCode.OBJECT_NOT_FOUND, "Not yet complete"))
                .thenReturn(new StoredObjectMetadata(TEST_BUCKET, openKey, reconcileFileSize, "video/mp4", "\"open-done\"", now));
        when(s3StoragePort.listParts(TEST_BUCKET, openKey, "s3-rec-open"))
                .thenReturn(new ListPartsResult(reconcileCompleteParts));

        // 3. Stale COMPLETING where HeadObject=404 and ListParts=NoSuchUpload -> FAILED
        VideoUploadSession staleNoSuchUpload = persistRawSession(
                alice, channel, VideoUploadSessionStatus.COMPLETING, "s3-rec-gone",
                now.plus(12, ChronoUnit.HOURS), UUID.randomUUID(), now.minusSeconds(120)
        );
        String goneKey = videoAssetRepository.findById(staleNoSuchUpload.getVideoAsset().getId())
                .orElseThrow().getStorageKey();
        when(s3StoragePort.headObject(TEST_BUCKET, goneKey))
                .thenThrow(new StorageException(StorageException.ErrorCode.OBJECT_NOT_FOUND, "No object"));
        when(s3StoragePort.listParts(TEST_BUCKET, goneKey, "s3-rec-gone"))
                .thenThrow(new StorageException(StorageException.ErrorCode.UPLOAD_NOT_FOUND, "NoSuchUpload"));

        // Clear the session #1 (s3-premute) from COMPLETING by moving it out of COMPLETING so only 2 & 3 are processed here
        jdbcTemplate.update(
                "UPDATE video_upload_sessions SET status = 'FAILED', completion_attempt_id = NULL, completion_lease_expires_at = NULL WHERE id = ?",
                sessionId
        );

        reconciliationService.reconcileStaleCompletingSessions(Instant.now());

        verify(s3StoragePort).completeMultipartUpload(
                Mockito.argThat(cmd -> "s3-rec-open".equals(cmd.uploadId()))
        );
        assertThat(sessionRepository.findById(staleOpenComplete.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.COMPLETED);
        assertThat(sessionRepository.findById(staleNoSuchUpload.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.FAILED);
    }

    @Test
    void expiredActiveCommitsAbortingBeforeS3CallAndPreventsDuplicateConcurrentSchedulerAborts() throws Exception {
        User alice = createUser("mp-sched-safe@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Scheduler Safety", "scheduler_safety");
        Instant now = Instant.now();

        // 1. Expired ACTIVE session where S3 throws TIMEOUT -> ABORTING is committed before S3 call and retained for retry
        VideoUploadSession transientFailSession = persistRawSession(
                alice, channel, VideoUploadSessionStatus.ACTIVE, "s3-exp-transient",
                now.minusSeconds(120), null, null
        );
        doThrow(new StorageException(StorageException.ErrorCode.TIMEOUT, "S3 timeout during expired abort"))
                .doNothing()
                .when(s3StoragePort).abortMultipartUpload(Mockito.argThat(cmd -> "s3-exp-transient".equals(cmd.uploadId())));

        int firstPass = reconciliationService.reconcileExpiredActiveSessions(Instant.now());
        assertThat(firstPass).isZero();
        assertThat(sessionRepository.findById(transientFailSession.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.ABORTING);

        // Retry via stale-ABORTING reconciliation succeeds cleanly
        int retryPass = reconciliationService.reconcileStaleAbortingSessions(Instant.now().plusSeconds(1));
        assertThat(retryPass).isEqualTo(1);
        assertThat(sessionRepository.findById(transientFailSession.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.ABORTED);

        // 2. Concurrent scheduler threads racing on an expired ACTIVE session -> S3 AbortMultipartUpload invoked only ONCE
        VideoUploadSession raceExpired = persistRawSession(
                alice, channel, VideoUploadSessionStatus.ACTIVE, "s3-exp-race",
                now.minusSeconds(120), null, null
        );
        doNothing().when(s3StoragePort).abortMultipartUpload(Mockito.argThat(cmd -> "s3-exp-race".equals(cmd.uploadId())));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> s1 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return reconciliationService.reconcileExpiredActiveSessions(Instant.now());
            });
            Future<Integer> s2 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return reconciliationService.reconcileExpiredActiveSessions(Instant.now());
            });
            ready.await();
            start.countDown();

            assertThat(s1.get() + s2.get()).isEqualTo(1);
        }

        verify(s3StoragePort, times(1)).abortMultipartUpload(
                Mockito.argThat(cmd -> "s3-exp-race".equals(cmd.uploadId()))
        );
        assertThat(sessionRepository.findById(raceExpired.getId()).orElseThrow().getStatus())
                .isEqualTo(VideoUploadSessionStatus.EXPIRED);
    }

    private VideoUploadSession persistRawSession(
            User owner,
            Channel channel,
            VideoUploadSessionStatus status,
            String s3UploadId,
            Instant expiresAt,
            UUID attemptId,
            Instant leaseExpiresAt
    ) {
        Video video = new Video(channel, "Reconcile Video " + UUID.randomUUID());
        video.setVisibility(VideoVisibility.PRIVATE);
        video.setProcessingStatus(VideoProcessingStatus.PENDING_UPLOAD);
        video = videoRepository.saveAndFlush(video);

        VideoAsset asset = new VideoAsset(
                video,
                VideoAssetType.ORIGINAL,
                "source",
                TEST_BUCKET,
                "channels/" + channel.getId() + "/videos/" + video.getId() + "/original/source.mp4"
        );
        asset.setStatus(VideoAssetStatus.PENDING);
        asset.setMimeType("video/mp4");
        asset.setFileSizeBytes(12_582_912L);
        asset = videoAssetRepository.saveAndFlush(asset);

        VideoUploadSession session = new VideoUploadSession(
                owner,
                channel,
                video,
                asset,
                "video/mp4",
                12_582_912L,
                PART_SIZE_BYTES,
                3,
                expiresAt
        );
        if (status == VideoUploadSessionStatus.ACTIVE) {
            session.activate(s3UploadId);
        } else if (status == VideoUploadSessionStatus.ABORTING) {
            session.activate(s3UploadId);
            session.markAborting();
        } else if (status == VideoUploadSessionStatus.COMPLETING) {
            session.activate(s3UploadId);
            session.beginCompletion(attemptId, leaseExpiresAt);
        }
        return sessionRepository.saveAndFlush(session);
    }

    private JsonNode initiateMultipart(String jwt, UUID channelId, long fileSizeBytes) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/videos/multipart-uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Multipart Test Video",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d,
                                  "storageBucket": "spoofed-bucket",
                                  "storageKey": "spoofed/key.mp4",
                                  "s3UploadId": "spoofed-upload-id"
                                }
                                """.formatted(channelId, fileSizeBytes)))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private User createUser(String email, String displayName, UserStatus status) {
        User user = new User(email, displayName);
        user.setStatus(status);
        return userRepository.saveAndFlush(user);
    }

    private Channel createChannel(User owner, String name, String handle) {
        return channelRepository.saveAndFlush(new Channel(owner, name, handle));
    }

    private String generateJwt(User user) {
        return jwtTokenService.generateAccessToken(user, List.of(VIEWER, CREATOR));
    }
}
