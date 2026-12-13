package com.streamsphere.backend.auth.infrastructure;

import com.streamsphere.backend.auth.domain.AuthProvider;
import com.streamsphere.backend.auth.domain.ExternalIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExternalIdentityRepository extends JpaRepository<ExternalIdentity, UUID> {

    Optional<ExternalIdentity> findByProviderAndProviderSubject(
            AuthProvider provider,
            String providerSubject
    );

    boolean existsByUserIdAndProvider(UUID userId, AuthProvider provider);
}
