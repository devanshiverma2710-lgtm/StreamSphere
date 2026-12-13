package com.streamsphere.backend.channel.infrastructure;

import com.streamsphere.backend.channel.domain.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
}
