package com.streamsphere.backend.video.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "streamsphere.storage.multipart")
public record MultipartUploadProperties(
        Integer maxActiveSessionsPerUser,
        Integer maxPartUrlsPerRequest,
        Duration sessionExpiration,
        Duration staleInitiatingThreshold,
        Duration staleAbortingThreshold,
        Duration completionLeaseDuration,
        Integer reconciliationBatchSize,
        Duration reconciliationFixedDelay,
        Reconciliation reconciliation
) {

    public MultipartUploadProperties {
        if (maxActiveSessionsPerUser == null || maxActiveSessionsPerUser <= 0) {
            maxActiveSessionsPerUser = 5;
        }
        if (maxPartUrlsPerRequest == null || maxPartUrlsPerRequest <= 0 || maxPartUrlsPerRequest > 50) {
            maxPartUrlsPerRequest = 50;
        }
        if (sessionExpiration == null || sessionExpiration.isNegative() || sessionExpiration.isZero()) {
            sessionExpiration = Duration.ofHours(24);
        }
        if (staleInitiatingThreshold == null || staleInitiatingThreshold.isNegative()) {
            staleInitiatingThreshold = Duration.ofMinutes(2);
        }
        if (staleAbortingThreshold == null || staleAbortingThreshold.isNegative()) {
            staleAbortingThreshold = Duration.ofSeconds(30);
        }
        if (completionLeaseDuration == null || completionLeaseDuration.isNegative() || completionLeaseDuration.isZero()) {
            completionLeaseDuration = Duration.ofSeconds(60);
        }
        if (reconciliationBatchSize == null || reconciliationBatchSize <= 0) {
            reconciliationBatchSize = 25;
        }
        if (reconciliationFixedDelay == null || reconciliationFixedDelay.isNegative() || reconciliationFixedDelay.isZero()) {
            reconciliationFixedDelay = Duration.ofSeconds(30);
        }
        if (reconciliation == null) {
            reconciliation = new Reconciliation(true);
        }
    }

    public boolean isReconciliationEnabled() {
        return reconciliation == null || reconciliation.enabled();
    }

    public record Reconciliation(Boolean enabled) {
        public Reconciliation {
            if (enabled == null) {
                enabled = Boolean.TRUE;
            }
        }
    }
}
