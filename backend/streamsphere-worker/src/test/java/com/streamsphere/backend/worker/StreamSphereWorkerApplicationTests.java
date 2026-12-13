package com.streamsphere.backend.worker;

import com.streamsphere.backend.video.application.MediaMimeTypeResolver;
import com.streamsphere.backend.video.application.S3ObjectKeyGenerator;
import com.streamsphere.backend.video.application.S3StoragePort;
import com.streamsphere.backend.video.infrastructure.AwsS3StorageAdapter;
import com.streamsphere.backend.video.infrastructure.S3StorageProperties;
import com.streamsphere.backend.video.infrastructure.VideoAssetRepository;
import com.streamsphere.backend.video.infrastructure.VideoRepository;
import com.streamsphere.backend.video.infrastructure.VideoUploadSessionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.ClassUtils;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "streamsphere.storage.s3.bucket=worker-test-bucket",
        "streamsphere.storage.s3.region=us-east-1"
})
class StreamSphereWorkerApplicationTests {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private S3StoragePort s3StoragePort;

    @Autowired
    private S3ObjectKeyGenerator keyGenerator;

    @Autowired
    private MediaMimeTypeResolver mimeTypeResolver;

    @Autowired
    private S3StorageProperties s3StorageProperties;

    @Autowired
    private VideoRepository videoRepository;

    @Autowired
    private VideoAssetRepository videoAssetRepository;

    @Autowired
    private VideoUploadSessionRepository sessionRepository;

    @Test
    void loadsNonWebWorkerWithoutFlywayWebServerOrSecurityAndWiresSharedS3AndJpa() {
        assertThat(ClassUtils.isPresent("org.springframework.web.servlet.DispatcherServlet", context.getClassLoader()))
                .isFalse();
        assertThat(ClassUtils.isPresent("org.flywaydb.core.Flyway", context.getClassLoader()))
                .isFalse();
        assertThat(ClassUtils.isPresent("org.springframework.security.web.SecurityFilterChain", context.getClassLoader()))
                .isFalse();

        assertThat(s3StoragePort).isInstanceOf(AwsS3StorageAdapter.class);
        assertThat(s3StorageProperties.isConfigured()).isTrue();
        assertThat(context.getBeanProvider(S3Client.class).getIfAvailable()).isNotNull();
        assertThat(context.getBeanProvider(S3Presigner.class).getIfAvailable()).isNotNull();
        assertThat(keyGenerator).isNotNull();
        assertThat(mimeTypeResolver).isNotNull();

        // Verifies live PostgreSQL connectivity and Hibernate schema validation passed on startup
        assertThat(videoRepository.count()).isGreaterThanOrEqualTo(0L);
        assertThat(videoAssetRepository.count()).isGreaterThanOrEqualTo(0L);
        assertThat(sessionRepository.count()).isGreaterThanOrEqualTo(0L);
    }
}
