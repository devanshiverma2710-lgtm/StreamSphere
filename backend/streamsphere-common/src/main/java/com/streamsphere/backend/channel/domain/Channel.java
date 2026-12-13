package com.streamsphere.backend.channel.domain;

import com.streamsphere.backend.common.domain.BaseEntity;
import com.streamsphere.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * Creator channel owned by a {@link User}. Display {@code name} and normalized
 * unique {@code handle} are modeled separately so names can be freely formatted.
 */
@Entity
@Table(name = "channels")
public class Channel extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @NotBlank
    @Size(max = 80)
    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @NotBlank
    @Size(min = 3, max = 40)
    @Pattern(regexp = "^[a-z0-9._-]{3,40}$")
    @Column(name = "handle", nullable = false, length = 40)
    private String handle;

    @Size(max = 1000)
    @Column(name = "description", length = 1000)
    private String description;

    @Size(max = 512)
    @Column(name = "avatar_url", length = 512)
    private String avatarUrl;

    @Column(name = "is_verified", nullable = false)
    private boolean verified;

    @Min(0)
    @Column(name = "subscriber_count", nullable = false)
    private long subscriberCount;

    protected Channel() {
    }

    public Channel(User user, String name, String handle) {
        this.user = user;
        this.name = name != null ? name.trim() : null;
        this.handle = normalizeHandle(handle);
    }

    @PrePersist
    @PreUpdate
    private void normalizeChannelFields() {
        if (this.name != null) {
            this.name = this.name.trim();
        }
        if (this.handle != null) {
            this.handle = normalizeHandle(this.handle);
        }
    }

    public static String normalizeHandle(String rawHandle) {
        if (rawHandle == null) {
            return null;
        }
        String trimmed = rawHandle.trim();
        String withoutAt = trimmed.startsWith("@") ? trimmed.substring(1) : trimmed;
        return withoutAt.toLowerCase(Locale.ROOT);
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name != null ? name.trim() : null;
    }

    public String getHandle() {
        return handle;
    }

    public void setHandle(String handle) {
        this.handle = normalizeHandle(handle);
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
    }

    public long getSubscriberCount() {
        return subscriberCount;
    }

    public void setSubscriberCount(long subscriberCount) {
        this.subscriberCount = subscriberCount;
    }
}
