package com.streamsphere.backend.auth.domain;

import com.streamsphere.backend.common.domain.BaseEntity;
import com.streamsphere.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * External OAuth/OIDC provider identity linked to a {@link User},
 * keyed by immutable provider subject ({@code sub}).
 */
@Entity
@Table(name = "external_identities")
public class ExternalIdentity extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 32)
    private AuthProvider provider;

    @NotBlank
    @Size(max = 255)
    @Column(name = "provider_subject", nullable = false, length = 255)
    private String providerSubject;

    @Size(max = 320)
    @Column(name = "email_at_link", length = 320)
    private String emailAtLink;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    protected ExternalIdentity() {
    }

    public ExternalIdentity(
            User user,
            AuthProvider provider,
            String providerSubject,
            String emailAtLink,
            boolean emailVerified
    ) {
        this.user = user;
        this.provider = provider;
        this.providerSubject = providerSubject != null ? providerSubject.trim() : null;
        this.emailAtLink = User.normalizeEmail(emailAtLink);
        this.emailVerified = emailVerified;
    }

    public User getUser() {
        return user;
    }

    public AuthProvider getProvider() {
        return provider;
    }

    public String getProviderSubject() {
        return providerSubject;
    }

    public String getEmailAtLink() {
        return emailAtLink;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }
}
