package com.streamsphere.backend.persistence;

import com.streamsphere.backend.channel.domain.Channel;
import com.streamsphere.backend.channel.infrastructure.ChannelRepository;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.infrastructure.UserRepository;
import com.streamsphere.backend.video.domain.Video;
import com.streamsphere.backend.video.domain.VideoAsset;
import com.streamsphere.backend.video.domain.VideoAssetType;
import com.streamsphere.backend.video.domain.VideoUploadSession;
import com.streamsphere.backend.video.domain.VideoUploadSessionStatus;
import com.streamsphere.backend.video.infrastructure.VideoAssetRepository;
import com.streamsphere.backend.video.infrastructure.VideoRepository;
import com.streamsphere.backend.video.infrastructure.VideoUploadSessionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class MultipartSchemaPersistenceIntegrationTest {

    private static final long PART_SIZE_10_MIB = 10L * 1024L * 1024L;
    private static final long TOTAL_SIZE_25_MIB = 25L * 1024L * 1024L;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ChannelRepository channelRepository;

    @Autowired
    private VideoRepository videoRepository;

    @Autowired
    private VideoAssetRepository videoAssetRepository;

    @Autowired
    private VideoUploadSessionRepository uploadSessionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    @AfterEach
    void cleanDatabaseInDependencyOrder() {
        uploadSessionRepository.deleteAllInBatch();
        videoAssetRepository.deleteAllInBatch();
        videoRepository.deleteAllInBatch();
        channelRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void persistsLifecycleTransitionsUuidV7AndEnforcesFencedCompletionUpdate() {
        TestGraph graph = createGraph("creator1@streamsphere.tv", "creator_one");
        Instant expiresAt = Instant.now().plus(24, ChronoUnit.HOURS);

        VideoUploadSession session = new VideoUploadSession(
                graph.user(),
                graph.channel(),
                graph.video(),
                graph.asset(),
                "video/mp4",
                TOTAL_SIZE_25_MIB,
                PART_SIZE_10_MIB,
                3,
                expiresAt
        );
        session = uploadSessionRepository.saveAndFlush(session);

        assertThat(session.getId()).isNotNull();
        assertThat(session.getId().version()).isEqualTo(7);
        assertThat(session.getStatus()).isEqualTo(VideoUploadSessionStatus.INITIATING);
        assertThat(session.getS3UploadId()).isNull();
        assertThat(session.getCompletionAttemptId()).isNull();
        assertThat(session.getCompletionLeaseExpiresAt()).isNull();
        assertThat(uploadSessionRepository.countByUserIdAndStatusIn(
                graph.user().getId(),
                List.of(
                        VideoUploadSessionStatus.INITIATING,
                        VideoUploadSessionStatus.ACTIVE,
                        VideoUploadSessionStatus.COMPLETING
                )
        )).isEqualTo(1L);

        // Activate with S3 upload ID
        session.activate("s3-upload-id-001");
        session = uploadSessionRepository.saveAndFlush(session);
        assertThat(session.getStatus()).isEqualTo(VideoUploadSessionStatus.ACTIVE);

        // Transition to COMPLETING with fenced attempt token & lease
        UUID attempt1 = UUID.randomUUID();
        session.beginCompletion(attempt1, Instant.now().plusSeconds(90));
        session = uploadSessionRepository.saveAndFlush(session);
        assertThat(session.getStatus()).isEqualTo(VideoUploadSessionStatus.COMPLETING);
        UUID sessionId = session.getId();

        // Stale fencing token cannot update PostgreSQL
        UUID staleAttempt = UUID.randomUUID();
        Integer staleUpdated = transactionTemplate.execute(status ->
                uploadSessionRepository.completeIfFenced(sessionId, staleAttempt, Instant.now())
        );
        assertThat(staleUpdated).isZero();

        // Matching fencing token finalizes COMPLETED and clears attempt/lease columns
        Integer validUpdated = transactionTemplate.execute(status ->
                uploadSessionRepository.completeIfFenced(sessionId, attempt1, Instant.now())
        );
        assertThat(validUpdated).isEqualTo(1);

        VideoUploadSession reloaded = uploadSessionRepository.findById(session.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(VideoUploadSessionStatus.COMPLETED);
        assertThat(reloaded.getCompletedAt()).isNotNull();
        assertThat(reloaded.getCompletionAttemptId()).isNull();
        assertThat(reloaded.getCompletionLeaseExpiresAt()).isNull();
    }

    @Test
    void compositeForeignKeysRejectMismatchedUserChannelVideoAndAssetRelationships() {
        TestGraph alice = createGraph("alice-fk@streamsphere.tv", "alice_fk");
        TestGraph bob = createGraph("bob-fk@streamsphere.tv", "bob_fk");

        // 1. Bob's userId paired with Alice's channelId -> fk_upload_sessions_channel_user
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(),
                bob.user().getId(),
                alice.channel().getId(),
                alice.video().getId(),
                alice.asset().getId(),
                "ACTIVE",
                PART_SIZE_10_MIB,
                3,
                TOTAL_SIZE_25_MIB,
                null,
                null
        )).isInstanceOf(DataIntegrityViolationException.class);

        // 2. Alice's channelId paired with Bob's videoId -> fk_upload_sessions_video_channel
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(),
                alice.user().getId(),
                alice.channel().getId(),
                bob.video().getId(),
                bob.asset().getId(),
                "ACTIVE",
                PART_SIZE_10_MIB,
                3,
                TOTAL_SIZE_25_MIB,
                null,
                null
        )).isInstanceOf(DataIntegrityViolationException.class);

        // 3. Alice's videoId paired with Bob's assetId -> fk_upload_sessions_asset_video
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(),
                alice.user().getId(),
                alice.channel().getId(),
                alice.video().getId(),
                bob.asset().getId(),
                "ACTIVE",
                PART_SIZE_10_MIB,
                3,
                TOTAL_SIZE_25_MIB,
                null,
                null
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void enforcesStatusSizePartCountAndCompletionFencingCheckConstraints() {
        TestGraph g = createGraph("checks@streamsphere.tv", "checks_chan");
        Instant lease = Instant.now().plusSeconds(90);

        // Invalid status
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(), g.user().getId(), g.channel().getId(), g.video().getId(), g.asset().getId(),
                "UNKNOWN_STATUS", PART_SIZE_10_MIB, 3, TOTAL_SIZE_25_MIB, null, null
        )).isInstanceOf(DataIntegrityViolationException.class);

        // expected_file_size_bytes <= 0
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(), g.user().getId(), g.channel().getId(), g.video().getId(), g.asset().getId(),
                "ACTIVE", PART_SIZE_10_MIB, 1, 0L, null, null
        )).isInstanceOf(DataIntegrityViolationException.class);

        // part_size_bytes < 5 MiB (5_242_880)
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(), g.user().getId(), g.channel().getId(), g.video().getId(), g.asset().getId(),
                "ACTIVE", 5_242_879L, 3, TOTAL_SIZE_25_MIB, null, null
        )).isInstanceOf(DataIntegrityViolationException.class);

        // expected_part_count > 10_000 or < 1
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(), g.user().getId(), g.channel().getId(), g.video().getId(), g.asset().getId(),
                "ACTIVE", PART_SIZE_10_MIB, 10_001, TOTAL_SIZE_25_MIB, null, null
        )).isInstanceOf(DataIntegrityViolationException.class);

        // COMPLETING missing completion_attempt_id
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(), g.user().getId(), g.channel().getId(), g.video().getId(), g.asset().getId(),
                "COMPLETING", PART_SIZE_10_MIB, 3, TOTAL_SIZE_25_MIB, null, lease
        )).isInstanceOf(DataIntegrityViolationException.class);

        // COMPLETING missing completion_lease_expires_at
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(), g.user().getId(), g.channel().getId(), g.video().getId(), g.asset().getId(),
                "COMPLETING", PART_SIZE_10_MIB, 3, TOTAL_SIZE_25_MIB, UUID.randomUUID(), null
        )).isInstanceOf(DataIntegrityViolationException.class);

        // Non-COMPLETING status with non-null completion_attempt_id or lease
        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(), g.user().getId(), g.channel().getId(), g.video().getId(), g.asset().getId(),
                "ACTIVE", PART_SIZE_10_MIB, 3, TOTAL_SIZE_25_MIB, UUID.randomUUID(), lease
        )).isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> insertSessionRaw(
                UUID.randomUUID(), g.user().getId(), g.channel().getId(), g.video().getId(), g.asset().getId(),
                "COMPLETED", PART_SIZE_10_MIB, 3, TOTAL_SIZE_25_MIB, null, lease
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void partialUniqueIndexAllowsOnlyOneActiveSessionPerAssetAndPermitsRetryAfterTerminalState() {
        TestGraph g = createGraph("unique@streamsphere.tv", "unique_chan");
        Instant expiresAt = Instant.now().plus(24, ChronoUnit.HOURS);

        VideoUploadSession first = new VideoUploadSession(
                g.user(), g.channel(), g.video(), g.asset(),
                "video/mp4", TOTAL_SIZE_25_MIB, PART_SIZE_10_MIB, 3, expiresAt
        );
        first.activate("upload-id-1");
        first = uploadSessionRepository.saveAndFlush(first);

        // Second concurrent active session for the same VideoAsset rejected by uq_upload_sessions_active_asset
        VideoUploadSession conflicting = new VideoUploadSession(
                g.user(), g.channel(), g.video(), g.asset(),
                "video/mp4", TOTAL_SIZE_25_MIB, PART_SIZE_10_MIB, 3, expiresAt
        );
        conflicting.activate("upload-id-2");
        assertThatThrownBy(() -> uploadSessionRepository.saveAndFlush(conflicting))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Transition first session to ABORTING -> still blocks a new session on the same asset
        first.markAborting();
        first = uploadSessionRepository.saveAndFlush(first);

        VideoUploadSession whileAborting = new VideoUploadSession(
                g.user(), g.channel(), g.video(), g.asset(),
                "video/mp4", TOTAL_SIZE_25_MIB, PART_SIZE_10_MIB, 3, expiresAt
        );
        assertThatThrownBy(() -> uploadSessionRepository.saveAndFlush(whileAborting))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Once ABORTED (terminal), a new session with a new s3_upload_id for the same asset is allowed
        first.markAborted(Instant.now());
        uploadSessionRepository.saveAndFlush(first);

        VideoUploadSession replacement = new VideoUploadSession(
                g.user(), g.channel(), g.video(), g.asset(),
                "video/mp4", TOTAL_SIZE_25_MIB, PART_SIZE_10_MIB, 3, expiresAt
        );
        replacement.activate("upload-id-3");
        replacement = uploadSessionRepository.saveAndFlush(replacement);
        assertThat(replacement.getStatus()).isEqualTo(VideoUploadSessionStatus.ACTIVE);
    }

    @Test
    void verifiesExpectedV3PartialAndLookupIndexesExistInPostgresql() {
        List<String> indexNames = jdbcTemplate.queryForList(
                """
                SELECT indexname
                FROM pg_indexes
                WHERE schemaname = 'public'
                  AND tablename = 'video_upload_sessions'
                """,
                String.class
        );

        assertThat(indexNames).contains(
                "uq_upload_sessions_active_asset",
                "idx_upload_sessions_user_active",
                "idx_upload_sessions_video_id",
                "idx_upload_sessions_stale_initiating",
                "idx_upload_sessions_expiry",
                "idx_upload_sessions_stale_aborting",
                "idx_upload_sessions_stale_completing"
        );

        String staleCompletingDef = jdbcTemplate.queryForObject(
                """
                SELECT indexdef
                FROM pg_indexes
                WHERE schemaname = 'public'
                  AND tablename = 'video_upload_sessions'
                  AND indexname = 'idx_upload_sessions_stale_completing'
                """,
                String.class
        );
        assertThat(staleCompletingDef).contains("(completion_lease_expires_at)");
        assertThat(staleCompletingDef).contains("WHERE ((status)::text = 'COMPLETING'::text)");
    }

    private void insertSessionRaw(
            UUID id,
            UUID userId,
            UUID channelId,
            UUID videoId,
            UUID assetId,
            String status,
            long partSizeBytes,
            int expectedPartCount,
            long expectedFileSizeBytes,
            UUID completionAttemptId,
            Instant completionLeaseExpiresAt
    ) {
        Instant expiresAt = Instant.now().plus(24, ChronoUnit.HOURS);
        jdbcTemplate.update(
                """
                INSERT INTO video_upload_sessions (
                    id, user_id, channel_id, video_id, video_asset_id,
                    s3_upload_id, expected_mime_type, expected_file_size_bytes,
                    part_size_bytes, expected_part_count, status,
                    completion_attempt_id, completion_lease_expires_at, expires_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                userId,
                channelId,
                videoId,
                assetId,
                "s3-raw-" + id,
                "video/mp4",
                expectedFileSizeBytes,
                partSizeBytes,
                expectedPartCount,
                status,
                completionAttemptId,
                completionLeaseExpiresAt != null ? Timestamp.from(completionLeaseExpiresAt) : null,
                Timestamp.from(expiresAt)
        );
    }

    private TestGraph createGraph(String email, String handle) {
        User user = userRepository.saveAndFlush(new User(email, handle));
        Channel channel = channelRepository.saveAndFlush(new Channel(user, handle, handle));
        Video video = videoRepository.saveAndFlush(new Video(channel, "Large Upload Video"));
        VideoAsset asset = videoAssetRepository.saveAndFlush(new VideoAsset(
                video,
                VideoAssetType.ORIGINAL,
                "source",
                "streamsphere-media-test",
                "channels/" + channel.getId() + "/videos/" + video.getId() + "/original/source.mp4"
        ));
        return new TestGraph(user, channel, video, asset);
    }

    private record TestGraph(User user, Channel channel, Video video, VideoAsset asset) {
    }
}
