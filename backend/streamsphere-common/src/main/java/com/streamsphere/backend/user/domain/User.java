package com.streamsphere.backend.user.domain;

import com.streamsphere.backend.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * Core user account entity. Authentication credentials and OAuth provider
 * identities are intentionally kept out of this table for Phase 2 auth modules.
 */
@Entity
@Table(name = "users")
public class User extends BaseEntity {

    @Email
    @NotBlank
    @Size(max = 320)
    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @NotBlank
    @Size(max = 80)
    @Column(name = "display_name", nullable = false, length = 80)
    private String displayName;

    @Size(max = 512)
    @Column(name = "avatar_url", length = 512)
    private String avatarUrl;

    @Size(max = 500)
    @Column(name = "bio", length = 500)
    private String bio;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private UserStatus status = UserStatus.ACTIVE;

    protected User() {
    }

    public User(String email, String displayName) {
        this.email = normalizeEmail(email);
        this.displayName = displayName != null ? displayName.trim() : null;
        this.status = UserStatus.ACTIVE;
    }

    @PrePersist
    @PreUpdate
    private void normalizeUserFields() {
        if (this.email != null) {
            this.email = normalizeEmail(this.email);
        }
        if (this.displayName != null) {
            this.displayName = this.displayName.trim();
        }
    }

    public static String normalizeEmail(String rawEmail) {
        return rawEmail == null ? null : rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = normalizeEmail(email);
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName != null ? displayName.trim() : null;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }
}
