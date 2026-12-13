package com.streamsphere.backend.video.domain;

public enum VideoAssetStatus {
    PENDING,
    READY,
    FAILED,
    PENDING_DELETE,
    DELETE_FAILED,
    DELETED
}
