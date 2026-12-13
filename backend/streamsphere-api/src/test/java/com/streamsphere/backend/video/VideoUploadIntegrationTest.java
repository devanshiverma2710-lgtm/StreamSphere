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
import com.streamsphere.backend.video.domain.VideoVisibility;
import com.streamsphere.backend.video.infrastructure.VideoAssetRepository;
import com.streamsphere.backend.video.infrastructure.VideoRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.streamsphere.backend.auth.domain.RoleName.CREATOR;
import static com.streamsphere.backend.auth.domain.RoleName.VIEWER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "streamsphere.storage.s3.bucket=streamsphere-media-test",
        "streamsphere.storage.s3.region=us-east-1",
        "streamsphere.storage.s3.max-video-upload-bytes=52428800"
})
class VideoUploadIntegrationTest {

    private static final long TEST_MAX_BYTES = 52_428_800L; // 50 MiB

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private S3StoragePort s3StoragePort;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ChannelRepository channelRepository;

    @Autowired
    private VideoRepository videoRepository;

    @Autowired
    private VideoAssetRepository videoAssetRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserCredentialRepository userCredentialRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private JwtTokenService jwtTokenService;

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
        videoAssetRepository.deleteAllInBatch();
        videoRepository.deleteAllInBatch();
        channelRepository.deleteAllInBatch();
        refreshTokenRepository.deleteAllInBatch();
        userRoleRepository.deleteAllInBatch();
        userCredentialRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void rejectsUnauthenticatedUploadRequests() throws Exception {
        UUID randomId = UUID.randomUUID();
        mockMvc.perform(post("/api/v1/videos/uploads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Test Video",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": 1024
                                }
                                """.formatted(randomId)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-url", randomId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", randomId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-abort", randomId))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(s3StoragePort);
    }

    @Test
    void rejectsUploadToAnotherUsersChannelAndSuspendedUsers() throws Exception {
        User alice = createUser("alice-owner@example.com", "Alice", UserStatus.ACTIVE);
        User bob = createUser("bob-attacker@example.com", "Bob", UserStatus.ACTIVE);
        Channel aliceChannel = createChannel(alice, "Alice Channel", "alice_channel");

        String bobJwt = generateJwt(bob);
        mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Unauthorized Upload",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": 2048
                                }
                                """.formatted(aliceChannel.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CHANNEL_OWNERSHIP_REQUIRED"));

        alice.setStatus(UserStatus.SUSPENDED);
        userRepository.saveAndFlush(alice);
        String aliceJwt = generateJwt(alice);

        mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Suspended Upload",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": 2048
                                }
                                """.formatted(aliceChannel.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

        assertThat(videoRepository.count()).isZero();
        assertThat(videoAssetRepository.count()).isZero();
        verifyNoInteractions(s3StoragePort);
    }

    @Test
    void rejectsInvalidMimeTypeAndOversizedOrInvalidFileSizes() throws Exception {
        User alice = createUser("alice-validate@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Alice Tech", "alice_tech");
        String jwt = generateJwt(alice);

        // Unsupported MIME type
        mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Bad Mime",
                                  "mimeType": "video/x-msvideo",
                                  "fileSizeBytes": 2048
                                }
                                """.formatted(channel.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        // Oversized file (> TEST_MAX_BYTES)
        mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Too Large",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": %d
                                }
                                """.formatted(channel.getId(), TEST_MAX_BYTES + 1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FILE_SIZE"));

        // Zero / negative file size rejected by validation
        mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Zero Size",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": 0
                                }
                                """.formatted(channel.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(videoRepository.count()).isZero();
        assertThat(videoAssetRepository.count()).isZero();
        verifyNoInteractions(s3StoragePort);
    }

    @Test
    void initiatesUploadGeneratesServerKeyRenewsUrlWithoutDuplicatesAndCompletesWithAuthoritativeMetadata() throws Exception {
        User alice = createUser("alice-flow@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Alice Studio", "alice_studio");
        String jwt = generateJwt(alice);

        stubPresigner(URI.create("https://s3.example.test/presigned-put-1"));

        // Include ignored spoofed userId/storageBucket/storageKey fields to verify server derives them
        MvcResult initResult = mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "  Spring Boot S3 Deep Dive  ",
                                  "description": "Architecture walkthrough",
                                  "category": "Engineering",
                                  "isShort": false,
                                  "mimeType": " VIDEO/MP4 ",
                                  "fileSizeBytes": 5000000,
                                  "userId": "%s",
                                  "storageBucket": "evil-bucket",
                                  "storageKey": "../etc/passwd"
                                }
                                """.formatted(channel.getId(), UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channelId").value(channel.getId().toString()))
                .andExpect(jsonPath("$.processingStatus").value("PENDING_UPLOAD"))
                .andExpect(jsonPath("$.assetStatus").value("PENDING"))
                .andExpect(jsonPath("$.uploadUrl").value("https://s3.example.test/presigned-put-1"))
                .andExpect(jsonPath("$.requiredHeaders['content-type']").value("video/mp4"))
                .andReturn();

        JsonNode initJson = jsonMapper.readTree(initResult.getResponse().getContentAsString());
        UUID videoId = UUID.fromString(initJson.get("videoId").asString());
        UUID assetId = UUID.fromString(initJson.get("assetId").asString());
        assertThat(videoId.version()).isEqualTo(7);
        assertThat(assetId.version()).isEqualTo(7);

        Video savedVideo = videoRepository.findById(videoId).orElseThrow();
        assertThat(savedVideo.getVisibility()).isEqualTo(VideoVisibility.PRIVATE);
        assertThat(savedVideo.getProcessingStatus()).isEqualTo(VideoProcessingStatus.PENDING_UPLOAD);

        VideoAsset savedAsset = videoAssetRepository.findById(assetId).orElseThrow();
        String expectedKey = "channels/" + channel.getId() + "/videos/" + videoId + "/original/source.mp4";
        assertThat(savedAsset.getAssetType()).isEqualTo(VideoAssetType.ORIGINAL);
        assertThat(savedAsset.getRenditionLabel()).isEqualTo("source");
        assertThat(savedAsset.getStatus()).isEqualTo(VideoAssetStatus.PENDING);
        assertThat(savedAsset.getStorageBucket()).isEqualTo("streamsphere-media-test");
        assertThat(savedAsset.getStorageKey()).isEqualTo(expectedKey);

        // Renew upload URL reuses exact same bucket/key without creating duplicate DB rows
        stubPresigner(URI.create("https://s3.example.test/presigned-put-renewed"));
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-url", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.videoId").value(videoId.toString()))
                .andExpect(jsonPath("$.assetId").value(assetId.toString()))
                .andExpect(jsonPath("$.uploadUrl").value("https://s3.example.test/presigned-put-renewed"));

        assertThat(videoRepository.count()).isEqualTo(1L);
        assertThat(videoAssetRepository.count()).isEqualTo(1L);

        ArgumentCaptor<PresignPutCommand> presignCaptor = ArgumentCaptor.forClass(PresignPutCommand.class);
        verify(s3StoragePort, times(2)).generatePresignedPutUrl(presignCaptor.capture());
        assertThat(presignCaptor.getAllValues())
                .extracting(PresignPutCommand::key)
                .containsExactly(expectedKey, expectedKey);

        // Complete upload verifies S3 object and persists S3's authoritative fileSizeBytes (4_950_000L)
        when(s3StoragePort.headObject("streamsphere-media-test", expectedKey)).thenReturn(
                new StoredObjectMetadata(
                        "streamsphere-media-test",
                        expectedKey,
                        4_950_000L,
                        "video/mp4",
                        "\"etag-1\"",
                        Instant.now()
                )
        );

        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.videoId").value(videoId.toString()))
                .andExpect(jsonPath("$.assetId").value(assetId.toString()))
                .andExpect(jsonPath("$.processingStatus").value("UPLOADED"))
                .andExpect(jsonPath("$.assetStatus").value("READY"))
                .andExpect(jsonPath("$.fileSizeBytes").value(4_950_000L))
                .andExpect(jsonPath("$.mimeType").value("video/mp4"));

        Video completedVideo = videoRepository.findById(videoId).orElseThrow();
        VideoAsset completedAsset = videoAssetRepository.findById(assetId).orElseThrow();
        assertThat(completedVideo.getProcessingStatus()).isEqualTo(VideoProcessingStatus.UPLOADED);
        assertThat(completedAsset.getStatus()).isEqualTo(VideoAssetStatus.READY);
        assertThat(completedAsset.getFileSizeBytes()).isEqualTo(4_950_000L);

        // Duplicate completion is idempotent without calling S3 HeadObject again
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processingStatus").value("UPLOADED"))
                .andExpect(jsonPath("$.assetStatus").value("READY"));

        verify(s3StoragePort, times(1)).headObject("streamsphere-media-test", expectedKey);

        // URL renewal after completion is rejected
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-url", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_UPLOAD_STATE"));

        assertThat(videoRepository.count()).isEqualTo(1L);
        assertThat(videoAssetRepository.count()).isEqualTo(1L);
    }

    @Test
    void rejectsCompletionOnMissingS3ObjectInvalidActualLengthOrInvalidActualContentTypeWithoutMutatingState() throws Exception {
        User alice = createUser("alice-headfail@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Alice Fails", "alice_fails");
        String jwt = generateJwt(alice);
        UUID videoId = initiateTestUpload(jwt, channel.getId());
        String key = videoAssetRepository.findAll().getFirst().getStorageKey();

        // 1. Missing S3 object -> 409 UPLOAD_OBJECT_NOT_FOUND
        when(s3StoragePort.headObject("streamsphere-media-test", key))
                .thenThrow(new StorageException(StorageException.ErrorCode.OBJECT_NOT_FOUND, "Not in S3"));

        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UPLOAD_OBJECT_NOT_FOUND"));

        // 2. Invalid actual content length (0 bytes, and > maxVideoUploadBytes)
        doReturn(new StoredObjectMetadata("streamsphere-media-test", key, 0L, "video/mp4", "\"e\"", Instant.now()))
                .when(s3StoragePort).headObject("streamsphere-media-test", key);
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_UPLOAD_OBJECT"));

        doReturn(new StoredObjectMetadata("streamsphere-media-test", key, TEST_MAX_BYTES + 100L, "video/mp4", "\"e\"", Instant.now()))
                .when(s3StoragePort).headObject("streamsphere-media-test", key);
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_UPLOAD_OBJECT"));

        // 3. Invalid actual content type (image/png instead of video/mp4)
        doReturn(new StoredObjectMetadata("streamsphere-media-test", key, 2048L, "image/png", "\"e\"", Instant.now()))
                .when(s3StoragePort).headObject("streamsphere-media-test", key);
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", videoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_UPLOAD_OBJECT"));

        // Video and asset remain PENDING_UPLOAD / PENDING so creator can retry upload cleanly
        assertThat(videoRepository.findById(videoId).orElseThrow().getProcessingStatus())
                .isEqualTo(VideoProcessingStatus.PENDING_UPLOAD);
        assertThat(videoAssetRepository.findAll().getFirst().getStatus())
                .isEqualTo(VideoAssetStatus.PENDING);
    }

    @Test
    void concurrentCompletionSucceedsIdempotentlyWithSingleRecord() throws Exception {
        User alice = createUser("alice-concurrent@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Alice Concurrent", "alice_concurrent");
        String jwt = generateJwt(alice);
        UUID videoId = initiateTestUpload(jwt, channel.getId());
        String key = videoAssetRepository.findAll().getFirst().getStorageKey();

        when(s3StoragePort.headObject("streamsphere-media-test", key)).thenReturn(
                new StoredObjectMetadata("streamsphere-media-test", key, 4096L, "video/mp4", "\"etag\"", Instant.now())
        );

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> f1 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", videoId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                        .andReturn().getResponse().getStatus();
            });
            Future<Integer> f2 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", videoId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                        .andReturn().getResponse().getStatus();
            });
            ready.await();
            start.countDown();

            assertThat(List.of(f1.get(), f2.get())).containsExactly(200, 200);
        }

        assertThat(videoRepository.count()).isEqualTo(1L);
        assertThat(videoAssetRepository.count()).isEqualTo(1L);
        assertThat(videoRepository.findById(videoId).orElseThrow().getProcessingStatus())
                .isEqualTo(VideoProcessingStatus.UPLOADED);
        assertThat(videoAssetRepository.findAll().getFirst().getStatus())
                .isEqualTo(VideoAssetStatus.READY);
    }

    @Test
    void abortMarksTerminalCleanupStateBlocksRenewalAndCompletionAndWinsWhenRacingCompletion() throws Exception {
        User alice = createUser("alice-abort@example.com", "Alice", UserStatus.ACTIVE);
        Channel channel = createChannel(alice, "Alice Abort", "alice_abort");
        String jwt = generateJwt(alice);

        // Flow 1: standard abort
        UUID abortedVideoId = initiateTestUpload(jwt, channel.getId());
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-abort", abortedVideoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processingStatus").value("FAILED"))
                .andExpect(jsonPath("$.assetStatus").value("PENDING_DELETE"));

        // Idempotent repeat abort
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-abort", abortedVideoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processingStatus").value("FAILED"))
                .andExpect(jsonPath("$.assetStatus").value("PENDING_DELETE"));

        // Renewal & completion blocked after abort
        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-url", abortedVideoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_UPLOAD_STATE"));

        mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", abortedVideoId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_UPLOAD_STATE"));

        Video abortedVideo = videoRepository.findById(abortedVideoId).orElseThrow();
        VideoAsset abortedAsset = videoAssetRepository.findAll().getFirst();
        assertThat(abortedVideo.getDeletedAt()).isNotNull();
        assertThat(abortedAsset.getDeletedAt()).isNotNull();
        assertThat(abortedAsset.getStatus()).isEqualTo(VideoAssetStatus.PENDING_DELETE);

        // Flow 2: /upload-complete starts HeadObject outside tx while /upload-abort runs concurrently
        UUID raceVideoId = initiateTestUpload(jwt, channel.getId());
        String raceKey = videoAssetRepository.findAll().stream()
                .filter(a -> a.getVideo().getId().equals(raceVideoId))
                .findFirst().orElseThrow().getStorageKey();

        CountDownLatch enteredHeadObject = new CountDownLatch(1);
        CountDownLatch allowHeadObjectToReturn = new CountDownLatch(1);
        when(s3StoragePort.headObject("streamsphere-media-test", raceKey)).thenAnswer(invocation -> {
            enteredHeadObject.countDown();
            allowHeadObjectToReturn.await(5, TimeUnit.SECONDS);
            return new StoredObjectMetadata("streamsphere-media-test", raceKey, 4096L, "video/mp4", "\"e\"", Instant.now());
        });

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<Integer> completeFuture = executor.submit(() ->
                    mockMvc.perform(post("/api/v1/videos/{videoId}/upload-complete", raceVideoId)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                            .andReturn().getResponse().getStatus()
            );

            assertThat(enteredHeadObject.await(5, TimeUnit.SECONDS)).isTrue();

            // Abort executes while complete is waiting on S3 HeadObject (because no DB tx/lock is held across S3 I/O!)
            mockMvc.perform(post("/api/v1/videos/{videoId}/upload-abort", raceVideoId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.processingStatus").value("FAILED"))
                    .andExpect(jsonPath("$.assetStatus").value("PENDING_DELETE"));

            allowHeadObjectToReturn.countDown();
            assertThat(completeFuture.get()).isEqualTo(409);
        }

        // State must remain FAILED / PENDING_DELETE so async cleanup can purge the late-arriving S3 object
        assertThat(videoRepository.findById(raceVideoId).orElseThrow().getProcessingStatus())
                .isEqualTo(VideoProcessingStatus.FAILED);
        VideoAsset raceAsset = videoAssetRepository.findAll().stream()
                .filter(a -> a.getVideo().getId().equals(raceVideoId))
                .findFirst().orElseThrow();
        assertThat(raceAsset.getStatus()).isEqualTo(VideoAssetStatus.PENDING_DELETE);
    }

    private UUID initiateTestUpload(String jwt, UUID channelId) throws Exception {
        stubPresigner(URI.create("https://s3.example.test/presigned-" + UUID.randomUUID()));
        MvcResult result = mockMvc.perform(post("/api/v1/videos/uploads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channelId": "%s",
                                  "title": "Test Video",
                                  "mimeType": "video/mp4",
                                  "fileSizeBytes": 4096
                                }
                                """.formatted(channelId)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(jsonMapper.readTree(result.getResponse().getContentAsString()).get("videoId").asString());
    }

    private void stubPresigner(URI uri) {
        when(s3StoragePort.generatePresignedPutUrl(any(PresignPutCommand.class)))
                .thenReturn(new PresignedUploadResult(
                        uri,
                        Map.of("content-type", "video/mp4", "content-length", "5000000"),
                        Instant.now().plus(10, ChronoUnit.MINUTES)
                ));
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
