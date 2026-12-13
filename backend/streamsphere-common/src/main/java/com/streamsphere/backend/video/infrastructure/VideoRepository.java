package com.streamsphere.backend.video.infrastructure;

import com.streamsphere.backend.video.domain.Video;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface VideoRepository extends JpaRepository<Video, UUID> {

    @Query("SELECT v FROM Video v JOIN FETCH v.channel c JOIN FETCH c.user WHERE v.id = :videoId")
    Optional<Video> findByIdWithChannel(@Param("videoId") UUID videoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM Video v JOIN FETCH v.channel c JOIN FETCH c.user WHERE v.id = :videoId")
    Optional<Video> findByIdWithChannelForUpdate(@Param("videoId") UUID videoId);
}
