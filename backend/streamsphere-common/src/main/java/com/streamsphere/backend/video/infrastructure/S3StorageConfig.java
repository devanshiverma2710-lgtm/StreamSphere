package com.streamsphere.backend.video.infrastructure;

import com.streamsphere.backend.video.application.MediaMimeTypeResolver;
import com.streamsphere.backend.video.application.S3ObjectKeyGenerator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@EnableConfigurationProperties(S3StorageProperties.class)
public class S3StorageConfig {

    @Bean
    public MediaMimeTypeResolver mediaMimeTypeResolver(S3StorageProperties properties) {
        return new MediaMimeTypeResolver(
                properties.allowedVideoMimeTypes(),
                properties.allowedThumbnailMimeTypes()
        );
    }

    @Bean
    public S3ObjectKeyGenerator s3ObjectKeyGenerator(MediaMimeTypeResolver mimeTypeResolver) {
        return new S3ObjectKeyGenerator(mimeTypeResolver);
    }

    @Bean(destroyMethod = "close")
    @Conditional(S3ConfiguredCondition.class)
    public S3Client s3Client(S3StorageProperties properties) {
        S3Configuration serviceConfig = S3Configuration.builder()
                .pathStyleAccessEnabled(Boolean.TRUE.equals(properties.pathStyleAccessEnabled()))
                .build();

        ClientOverrideConfiguration overrideConfig = ClientOverrideConfiguration.builder()
                .apiCallAttemptTimeout(properties.apiCallAttemptTimeout())
                .apiCallTimeout(properties.apiCallTimeout())
                .build();

        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(DefaultCredentialsProvider.builder().build())
                .serviceConfiguration(serviceConfig)
                .overrideConfiguration(overrideConfig)
                .httpClientBuilder(
                        ApacheHttpClient.builder()
                                .connectionTimeout(properties.connectionTimeout())
                                .socketTimeout(properties.socketTimeout())
                );

        if (properties.endpointOverride() != null) {
            builder.endpointOverride(properties.endpointOverride());
        }

        return builder.build();
    }

    @Bean(destroyMethod = "close")
    @Conditional(S3ConfiguredCondition.class)
    public S3Presigner s3Presigner(S3StorageProperties properties) {
        S3Configuration serviceConfig = S3Configuration.builder()
                .pathStyleAccessEnabled(Boolean.TRUE.equals(properties.pathStyleAccessEnabled()))
                .build();

        S3Presigner.Builder builder = S3Presigner.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(DefaultCredentialsProvider.builder().build())
                .serviceConfiguration(serviceConfig);

        if (properties.endpointOverride() != null) {
            builder.endpointOverride(properties.endpointOverride());
        }

        return builder.build();
    }
}
