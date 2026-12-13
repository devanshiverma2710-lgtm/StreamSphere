package com.streamsphere.backend.video.infrastructure;

import com.streamsphere.backend.video.domain.VideoAsset;
import com.streamsphere.backend.video.domain.VideoAssetType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface VideoAssetRepository extends JpaRepository<VideoAsset, UUID> {

    Optional<VideoAsset> findByVideoIdAndAssetTypeAndRenditionLabel(
            UUID videoId,
            VideoAssetType assetType,
            String renditionLabel
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT va
            FROM VideoAsset va
            WHERE va.video.id = :videoId
              AND va.assetType = :assetType
              AND va.renditionLabel = :renditionLabel
            """)
    Optional<VideoAsset> findByVideoIdAndAssetTypeAndRenditionLabelForUpdate(
            @Param("videoId") UUID videoId,
            @Param("assetType") VideoAssetType assetType,
            @Param("renditionLabel") String renditionLabel
    );
}
