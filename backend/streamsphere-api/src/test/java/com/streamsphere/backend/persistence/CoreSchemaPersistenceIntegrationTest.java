package com.streamsphere.backend.persistence;

import com.streamsphere.backend.channel.domain.Channel;
import com.streamsphere.backend.channel.domain.Subscription;
import com.streamsphere.backend.channel.infrastructure.ChannelRepository;
import com.streamsphere.backend.channel.infrastructure.SubscriptionRepository;
import com.streamsphere.backend.user.domain.User;
import com.streamsphere.backend.user.domain.UserStatus;
import com.streamsphere.backend.user.infrastructure.UserRepository;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class CoreSchemaPersistenceIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ChannelRepository channelRepository;

    @Autowired
    private VideoRepository videoRepository;

    @Autowired
    private VideoAssetRepository videoAssetRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @BeforeEach
    @AfterEach
    void cleanDatabaseInDependencyOrder() {
        subscriptionRepository.deleteAllInBatch();
        videoAssetRepository.deleteAllInBatch();
        videoRepository.deleteAllInBatch();
        channelRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void persistsCoreEntityGraphWithUuidVersion7AndAuditTimestamps() {
        User creator = userRepository.saveAndFlush(new User("  Creator@StreamSphere.TV ", "Ada Lovelace"));
        User viewer = userRepository.saveAndFlush(new User("viewer@streamsphere.tv", "Grace Hopper"));

        Channel channel = new Channel(creator, "ByteCraft Studio", "@ByteCraft");
        channel.setDescription("Systems and backend architecture");
        channel.setVerified(true);
        channel = channelRepository.saveAndFlush(channel);

        Video video = new Video(channel, "Understanding UUIDv7 in PostgreSQL");
        video.setDescription("Why time-ordered UUIDs reduce B-tree fragmentation.");
        video.setCategory("Coding");
        video.setVisibility(VideoVisibility.PUBLIC);
        video.setProcessingStatus(VideoProcessingStatus.READY);
        video.setDurationSeconds(845);
        video.setPublishedAt(Instant.now());
        video = videoRepository.saveAndFlush(video);

        VideoAsset asset = new VideoAsset(
                video,
                VideoAssetType.MP4_RENDITION,
                "1080p",
                "streamsphere-media-dev",
                "videos/" + video.getId() + "/1080p.mp4"
        );
        asset.setStatus(VideoAssetStatus.READY);
        asset.setMimeType("video/mp4");
        asset.setWidth(1920);
        asset.setHeight(1080);
        asset.setBitrateKbps(4500);
        asset = videoAssetRepository.saveAndFlush(asset);

        Subscription subscription = subscriptionRepository.saveAndFlush(new Subscription(viewer, channel));

        assertThat(creator.getId()).isNotNull();
        assertThat(creator.getId().version()).isEqualTo(7);
        assertThat(creator.getEmail()).isEqualTo("creator@streamsphere.tv");
        assertThat(creator.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(creator.getCreatedAt()).isNotNull();
        assertThat(creator.getUpdatedAt()).isNotNull();

        assertThat(channel.getId().version()).isEqualTo(7);
        assertThat(channel.getName()).isEqualTo("ByteCraft Studio");
        assertThat(channel.getHandle()).isEqualTo("bytecraft");

        assertThat(video.getId().version()).isEqualTo(7);
        assertThat(video.getVisibility()).isEqualTo(VideoVisibility.PUBLIC);
        assertThat(video.getProcessingStatus()).isEqualTo(VideoProcessingStatus.READY);

        assertThat(asset.getId().version()).isEqualTo(7);
        assertThat(asset.getStatus()).isEqualTo(VideoAssetStatus.READY);

        assertThat(subscription.getId().version()).isEqualTo(7);
        assertThat(subscription.isNotificationsEnabled()).isTrue();
    }

    @Test
    void rejectsDuplicateEmailAfterNormalization() {
        userRepository.saveAndFlush(new User("user@StreamSphere.tv", "First User"));

        User duplicate = new User("USER@streamsphere.tv", "Second User");
        assertThatThrownBy(() -> userRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicateChannelHandleAfterNormalization() {
        User owner = userRepository.saveAndFlush(new User("owner@streamsphere.tv", "Owner"));
        channelRepository.saveAndFlush(new Channel(owner, "Channel One", "@ByteCraft"));

        Channel duplicate = new Channel(owner, "Channel Two", "bytecraft");
        assertThatThrownBy(() -> channelRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicateSubscriptionForSameUserAndChannel() {
        User creator = userRepository.saveAndFlush(new User("creator2@streamsphere.tv", "Creator"));
        User viewer = userRepository.saveAndFlush(new User("viewer2@streamsphere.tv", "Viewer"));
        Channel channel = channelRepository.saveAndFlush(new Channel(creator, "Lumina", "lumina"));

        subscriptionRepository.saveAndFlush(new Subscription(viewer, channel));

        Subscription duplicate = new Subscription(viewer, channel);
        assertThatThrownBy(() -> subscriptionRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void protectsAssetsWithOnDeleteRestrictAndRejectsDuplicateAssetVariant() {
        User creator = userRepository.saveAndFlush(new User("creator3@streamsphere.tv", "Creator"));
        Channel channel = channelRepository.saveAndFlush(new Channel(creator, "Orbit", "orbit"));
        Video video = videoRepository.saveAndFlush(new Video(channel, "Deep Infrared Imaging"));

        videoAssetRepository.saveAndFlush(new VideoAsset(
                video,
                VideoAssetType.MP4_RENDITION,
                "720p",
                "streamsphere-media-dev",
                "videos/" + video.getId() + "/720p.mp4"
        ));

        VideoAsset duplicateVariant = new VideoAsset(
                video,
                VideoAssetType.MP4_RENDITION,
                "720p",
                "streamsphere-media-dev",
                "videos/" + video.getId() + "/720p-retry.mp4"
        );
        assertThatThrownBy(() -> videoAssetRepository.saveAndFlush(duplicateVariant))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> {
            videoRepository.delete(video);
            videoRepository.flush();
        }).isInstanceOf(DataIntegrityViolationException.class);
    }
}
