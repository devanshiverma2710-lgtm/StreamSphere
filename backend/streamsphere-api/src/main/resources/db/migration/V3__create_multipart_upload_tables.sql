-- StreamSphere Multipart Upload Schema — Phase 3B Step 3, Substep 3.1
-- Preserves V1 and V2 untouched; adds composite unique constraints on existing PK-parent pairs
-- so video_upload_sessions enforces user -> channel -> video -> video_asset integrity in PostgreSQL.

ALTER TABLE channels
    ADD CONSTRAINT uq_channels_id_user UNIQUE (id, user_id);

ALTER TABLE videos
    ADD CONSTRAINT uq_videos_id_channel UNIQUE (id, channel_id);

ALTER TABLE video_assets
    ADD CONSTRAINT uq_video_assets_id_video UNIQUE (id, video_id);

CREATE TABLE video_upload_sessions (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    channel_id UUID NOT NULL,
    video_id UUID NOT NULL,
    video_asset_id UUID NOT NULL,
    s3_upload_id VARCHAR(255),
    expected_mime_type VARCHAR(100) NOT NULL,
    expected_file_size_bytes BIGINT NOT NULL,
    part_size_bytes BIGINT NOT NULL,
    expected_part_count INTEGER NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'INITIATING',
    completion_attempt_id UUID,
    completion_lease_expires_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    aborted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_video_upload_sessions PRIMARY KEY (id),
    CONSTRAINT fk_upload_sessions_channel_user
        FOREIGN KEY (channel_id, user_id) REFERENCES channels (id, user_id) ON DELETE RESTRICT,
    CONSTRAINT fk_upload_sessions_video_channel
        FOREIGN KEY (video_id, channel_id) REFERENCES videos (id, channel_id) ON DELETE RESTRICT,
    CONSTRAINT fk_upload_sessions_asset_video
        FOREIGN KEY (video_asset_id, video_id) REFERENCES video_assets (id, video_id) ON DELETE RESTRICT,
    CONSTRAINT uq_upload_sessions_asset_s3_upload
        UNIQUE (video_asset_id, s3_upload_id),
    CONSTRAINT chk_upload_sessions_status CHECK (
        status IN ('INITIATING', 'ACTIVE', 'COMPLETING', 'COMPLETED', 'ABORTING', 'ABORTED', 'EXPIRED', 'FAILED')
    ),
    CONSTRAINT chk_upload_sessions_mime_not_blank CHECK (LENGTH(TRIM(expected_mime_type)) > 0),
    CONSTRAINT chk_upload_sessions_upload_id_not_blank CHECK (
        s3_upload_id IS NULL OR LENGTH(TRIM(s3_upload_id)) > 0
    ),
    CONSTRAINT chk_upload_sessions_expected_size CHECK (expected_file_size_bytes > 0),
    CONSTRAINT chk_upload_sessions_part_size CHECK (part_size_bytes >= 5242880),
    CONSTRAINT chk_upload_sessions_part_count CHECK (expected_part_count BETWEEN 1 AND 10000),
    CONSTRAINT chk_upload_sessions_completion_fencing CHECK (
        (status = 'COMPLETING' AND completion_attempt_id IS NOT NULL AND completion_lease_expires_at IS NOT NULL)
        OR
        (status <> 'COMPLETING' AND completion_attempt_id IS NULL AND completion_lease_expires_at IS NULL)
    )
);

-- At most one active/finalizing/aborting session per VideoAsset
CREATE UNIQUE INDEX uq_upload_sessions_active_asset
    ON video_upload_sessions (video_asset_id)
    WHERE status IN ('INITIATING', 'ACTIVE', 'COMPLETING', 'ABORTING');

-- Active user concurrency quota (excludes ABORTING so aborted sessions free user quota immediately)
CREATE INDEX idx_upload_sessions_user_active
    ON video_upload_sessions (user_id)
    WHERE status IN ('INITIATING', 'ACTIVE', 'COMPLETING');

CREATE INDEX idx_upload_sessions_video_id
    ON video_upload_sessions (video_id, created_at DESC);

CREATE INDEX idx_upload_sessions_stale_initiating
    ON video_upload_sessions (created_at)
    WHERE status = 'INITIATING';

CREATE INDEX idx_upload_sessions_expiry
    ON video_upload_sessions (expires_at)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_upload_sessions_stale_aborting
    ON video_upload_sessions (updated_at)
    WHERE status = 'ABORTING';

CREATE INDEX idx_upload_sessions_stale_completing
    ON video_upload_sessions (completion_lease_expires_at)
    WHERE status = 'COMPLETING';
