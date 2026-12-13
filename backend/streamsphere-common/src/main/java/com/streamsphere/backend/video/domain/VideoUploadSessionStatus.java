package com.streamsphere.backend.video.domain;

public enum VideoUploadSessionStatus {
    INITIATING,
    ACTIVE,
    COMPLETING,
    COMPLETED,
    ABORTING,
    ABORTED,
    EXPIRED,
    FAILED
}
