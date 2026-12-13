package com.streamsphere.backend.video.infrastructure;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Matches only when both {@code streamsphere.storage.s3.bucket} and {@code streamsphere.storage.s3.region}
 * are configured with non-blank values so S3 clients are never created when S3 is unconfigured.
 */
public class S3ConfiguredCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        Environment env = context.getEnvironment();
        String bucket = env.getProperty("streamsphere.storage.s3.bucket");
        String region = env.getProperty("streamsphere.storage.s3.region");
        return bucket != null && !bucket.isBlank()
                && region != null && !region.isBlank();
    }
}
