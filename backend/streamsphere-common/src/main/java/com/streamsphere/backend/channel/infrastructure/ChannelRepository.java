package com.streamsphere.backend.channel.infrastructure;

import com.streamsphere.backend.channel.domain.Channel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ChannelRepository extends JpaRepository<Channel, UUID> {
}
