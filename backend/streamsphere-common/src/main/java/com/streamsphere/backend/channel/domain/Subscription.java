package com.streamsphere.backend.channel.domain;

import com.streamsphere.backend.common.domain.BaseEntity;
import com.streamsphere.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;

/**
 * Subscription link between a viewer {@link User} and a creator {@link Channel}.
 * Self-subscription prevention is enforced at the service layer.
 */
@Entity
@Table(name = "subscriptions")
public class Subscription extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "channel_id", nullable = false)
    private Channel channel;

    @Column(name = "notifications_enabled", nullable = false)
    private boolean notificationsEnabled = true;

    protected Subscription() {
    }

    public Subscription(User user, Channel channel) {
        this.user = user;
        this.channel = channel;
        this.notificationsEnabled = true;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Channel getChannel() {
        return channel;
    }

    public void setChannel(Channel channel) {
        this.channel = channel;
    }

    public boolean isNotificationsEnabled() {
        return notificationsEnabled;
    }

    public void setNotificationsEnabled(boolean notificationsEnabled) {
        this.notificationsEnabled = notificationsEnabled;
    }
}
