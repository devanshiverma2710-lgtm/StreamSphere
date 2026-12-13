-- StreamSphere Auth Schema — Phase 2B
-- Preserves V1 users table unchanged.
-- Dependency order: user_credentials, external_identities, refresh_tokens, roles -> user_roles

CREATE TABLE user_credentials (
    user_id UUID NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    email_verified_at TIMESTAMPTZ,
    failed_login_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    password_updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_user_credentials PRIMARY KEY (user_id),
    CONSTRAINT fk_user_credentials_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_user_credentials_password_hash_not_blank CHECK (LENGTH(TRIM(password_hash)) > 0),
    CONSTRAINT chk_user_credentials_failed_attempts_non_negative CHECK (failed_login_attempts >= 0)
);

CREATE TABLE external_identities (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    provider VARCHAR(32) NOT NULL,
    provider_subject VARCHAR(255) NOT NULL,
    email_at_link VARCHAR(320),
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_external_identities PRIMARY KEY (id),
    CONSTRAINT fk_external_identities_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_external_identities_provider_subject UNIQUE (provider, provider_subject),
    CONSTRAINT uq_external_identities_user_provider UNIQUE (user_id, provider),
    CONSTRAINT chk_external_identities_provider CHECK (provider IN ('GOOGLE')),
    CONSTRAINT chk_external_identities_subject_not_blank CHECK (LENGTH(TRIM(provider_subject)) > 0)
);

CREATE INDEX idx_external_identities_user_id
    ON external_identities (user_id);

CREATE TABLE refresh_tokens (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    family_id UUID NOT NULL,
    parent_id UUID,
    token_hash CHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    revoked_reason VARCHAR(32),
    user_agent VARCHAR(255),
    ip_address VARCHAR(45),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_refresh_tokens PRIMARY KEY (id),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_refresh_tokens_parent FOREIGN KEY (parent_id) REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    CONSTRAINT uq_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_refresh_tokens_hash_length CHECK (LENGTH(token_hash) = 64),
    CONSTRAINT chk_refresh_tokens_revoked_reason CHECK (
        revoked_reason IS NULL OR revoked_reason IN ('ROTATED', 'LOGOUT', 'LOGOUT_ALL', 'REUSE_DETECTED', 'ADMIN_REVOKED')
    )
);

CREATE INDEX idx_refresh_tokens_family_all
    ON refresh_tokens (family_id);

CREATE INDEX idx_refresh_tokens_family_active
    ON refresh_tokens (family_id)
    WHERE revoked_at IS NULL;

CREATE INDEX idx_refresh_tokens_parent_id
    ON refresh_tokens (parent_id)
    WHERE parent_id IS NOT NULL;

CREATE INDEX idx_refresh_tokens_user_active
    ON refresh_tokens (user_id)
    WHERE revoked_at IS NULL;

CREATE INDEX idx_refresh_tokens_cleanup
    ON refresh_tokens (expires_at, revoked_at);

CREATE TABLE roles (
    id UUID NOT NULL,
    name VARCHAR(32) NOT NULL,
    description VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_roles PRIMARY KEY (id),
    CONSTRAINT uq_roles_name UNIQUE (name),
    CONSTRAINT chk_roles_name CHECK (name IN ('VIEWER', 'CREATOR', 'ADMIN'))
);

INSERT INTO roles (id, name, description)
VALUES
    (gen_random_uuid(), 'VIEWER', 'Default viewer role assigned on registration'),
    (gen_random_uuid(), 'CREATOR', 'Creator role granted when a user creates a channel'),
    (gen_random_uuid(), 'ADMIN', 'Platform administrator role')
ON CONFLICT (name) DO NOTHING;

CREATE TABLE user_roles (
    user_id UUID NOT NULL,
    role_id UUID NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_user_roles PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE RESTRICT
);

CREATE INDEX idx_user_roles_role_id
    ON user_roles (role_id);
