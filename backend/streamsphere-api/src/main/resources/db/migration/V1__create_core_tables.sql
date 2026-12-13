-- StreamSphere Core Schema — Phase 1B
-- Dependency order: users -> channels -> videos -> video_assets -> subscriptions

CREATE TABLE users (
    id UUID NOT NULL,
    email VARCHAR(320) NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    avatar_url VARCHAR(512),
    bio VARCHAR(500),
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT chk_users_email_normalized CHECK (email = LOWER(TRIM(email)) AND LENGTH(email) > 0),
    CONSTRAINT chk_users_display_name_not_blank CHECK (LENGTH(TRIM(display_name)) > 0),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DELETED'))
);

CREATE INDEX idx_users_status
    ON users (status)
    WHERE status <> 'ACTIVE';

CREATE TABLE channels (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    name VARCHAR(80) NOT NULL,
    handle VARCHAR(40) NOT NULL,
    description VARCHAR(1000),
    avatar_url VARCHAR(512),
    is_verified BOOLEAN NOT NULL DEFAULT FALSE,
    subscriber_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_channels PRIMARY KEY (id),
    CONSTRAINT fk_channels_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT uq_channels_handle UNIQUE (handle),
    CONSTRAINT chk_channels_name_not_blank CHECK (LENGTH(TRIM(name)) > 0),
    CONSTRAINT chk_channels_handle_normalized CHECK (handle = LOWER(handle) AND handle ~ '^[a-z0-9._-]{3,40}$'),
    CONSTRAINT chk_channels_subscriber_count_non_negative CHECK (subscriber_count >= 0)
);

CREATE INDEX idx_channels_user_id
    ON channels (user_id);

CREATE TABLE videos (
    id UUID NOT NULL,
    channel_id UUID NOT NULL,
    title VARCHAR(150) NOT NULL,
    description TEXT,
    category VARCHAR(40),
    visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE',
    processing_status VARCHAR(24) NOT NULL DEFAULT 'PENDING_UPLOAD',
    duration_seconds INTEGER,
    is_short BOOLEAN NOT NULL DEFAULT FALSE,
    view_count BIGINT NOT NULL DEFAULT 0,
    published_at TIMESTAMPTZ,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_videos PRIMARY KEY (id),
    CONSTRAINT fk_videos_channel FOREIGN KEY (channel_id) REFERENCES channels (id) ON DELETE RESTRICT,
    CONSTRAINT chk_videos_title_not_blank CHECK (LENGTH(TRIM(title)) > 0),
    CONSTRAINT chk_videos_visibility CHECK (visibility IN ('PUBLIC', 'UNLISTED', 'PRIVATE')),
    CONSTRAINT chk_videos_processing_status CHECK (processing_status IN ('PENDING_UPLOAD', 'UPLOADED', 'PROCESSING', 'READY', 'FAILED')),
    CONSTRAINT chk_videos_duration_non_negative CHECK (duration_seconds IS NULL OR duration_seconds >= 0),
    CONSTRAINT chk_videos_view_count_non_negative CHECK (view_count >= 0)
);

CREATE INDEX idx_videos_public_feed
    ON videos (published_at DESC, id DESC)
    WHERE visibility = 'PUBLIC'
      AND processing_status = 'READY'
      AND deleted_at IS NULL;

CREATE INDEX idx_videos_category_public
    ON videos (category, published_at DESC, id DESC)
    WHERE visibility = 'PUBLIC'
      AND processing_status = 'READY'
      AND deleted_at IS NULL;

CREATE INDEX idx_videos_channel_published
    ON videos (channel_id, published_at DESC, id DESC)
    WHERE visibility = 'PUBLIC'
      AND processing_status = 'READY'
      AND deleted_at IS NULL;

CREATE INDEX idx_videos_channel_created
    ON videos (channel_id, created_at DESC)
    WHERE deleted_at IS NULL;

CREATE TABLE video_assets (
    id UUID NOT NULL,
    video_id UUID NOT NULL,
    asset_type VARCHAR(32) NOT NULL,
    rendition_label VARCHAR(32) NOT NULL DEFAULT 'default',
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    storage_bucket VARCHAR(128) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    mime_type VARCHAR(100),
    file_size_bytes BIGINT,
    width INTEGER,
    height INTEGER,
    bitrate_kbps INTEGER,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_video_assets PRIMARY KEY (id),
    CONSTRAINT fk_video_assets_video FOREIGN KEY (video_id) REFERENCES videos (id) ON DELETE RESTRICT,
    CONSTRAINT uq_video_assets_variant UNIQUE (video_id, asset_type, rendition_label),
    CONSTRAINT uq_video_assets_s3_object UNIQUE (storage_bucket, storage_key),
    CONSTRAINT chk_video_assets_type CHECK (asset_type IN ('ORIGINAL', 'THUMBNAIL', 'MP4_RENDITION', 'HLS_MANIFEST')),
    CONSTRAINT chk_video_assets_rendition_not_blank CHECK (LENGTH(TRIM(rendition_label)) > 0),
    CONSTRAINT chk_video_assets_status CHECK (status IN ('PENDING', 'READY', 'FAILED', 'PENDING_DELETE', 'DELETE_FAILED', 'DELETED')),
    CONSTRAINT chk_video_assets_bucket_not_blank CHECK (LENGTH(TRIM(storage_bucket)) > 0),
    CONSTRAINT chk_video_assets_key_not_blank CHECK (LENGTH(TRIM(storage_key)) > 0),
    CONSTRAINT chk_video_assets_file_size_non_negative CHECK (file_size_bytes IS NULL OR file_size_bytes >= 0),
    CONSTRAINT chk_video_assets_width_positive CHECK (width IS NULL OR width > 0),
    CONSTRAINT chk_video_assets_height_positive CHECK (height IS NULL OR height > 0),
    CONSTRAINT chk_video_assets_bitrate_positive CHECK (bitrate_kbps IS NULL OR bitrate_kbps > 0)
);

CREATE INDEX idx_video_assets_ready
    ON video_assets (video_id, asset_type)
    WHERE status = 'READY';

CREATE INDEX idx_video_assets_cleanup
    ON video_assets (status, updated_at)
    WHERE status IN ('PENDING_DELETE', 'DELETE_FAILED');

CREATE TABLE subscriptions (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    channel_id UUID NOT NULL,
    notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_subscriptions PRIMARY KEY (id),
    CONSTRAINT fk_subscriptions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_subscriptions_channel FOREIGN KEY (channel_id) REFERENCES channels (id) ON DELETE CASCADE,
    CONSTRAINT uq_subscriptions_user_channel UNIQUE (user_id, channel_id)
);

CREATE INDEX idx_subscriptions_user_created
    ON subscriptions (user_id, created_at DESC);

CREATE INDEX idx_subscriptions_channel_id
    ON subscriptions (channel_id);
