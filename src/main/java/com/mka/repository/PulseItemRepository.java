package com.mka.repository;

import com.mka.entity.PulseItem;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface PulseItemRepository extends JpaRepository<PulseItem, Long> {

    Optional<PulseItem> findByIdAndModerationStatus(Long id, ModerationStatus moderationStatus);

    Optional<PulseItem> findByIdAndPublicationStatusAndModerationStatus(
            Long id, PublicationStatus publicationStatus, ModerationStatus moderationStatus);

    Optional<PulseItem> findByIdAndPublicationStatusAndModerationStatusAndPublishedAtBefore(
            Long id, PublicationStatus publicationStatus, ModerationStatus moderationStatus, Instant publishedBefore);

    Optional<PulseItem> findByCandidateId(Long candidateId);

    boolean existsByCandidateId(Long candidateId);

    // Featured items query for Pulse discovery carousel
    Page<PulseItem> findByPublicationStatusAndPlacementAndModerationStatus(
            PublicationStatus publicationStatus,
            PulsePlacement placement,
            ModerationStatus moderationStatus,
            Pageable pageable);

    // Normal feed candidates query for feed merging
    Page<PulseItem> findByPublicationStatusAndPlacementAndModerationStatusAndPublishedAtBefore(
            PublicationStatus publicationStatus,
            PulsePlacement placement,
            ModerationStatus moderationStatus,
            Instant publishedBefore,
            Pageable pageable);

    // Topic-specific normal feed query
    Page<PulseItem> findByTopicIgnoreCaseAndPublicationStatusAndPlacementAndModerationStatusAndPublishedAtBefore(
            String topic,
            PublicationStatus publicationStatus,
            PulsePlacement placement,
            ModerationStatus moderationStatus,
            Instant publishedBefore,
            Pageable pageable);

    // Active featured items for discovery endpoint
    @Query("SELECT p FROM PulseItem p WHERE p.publicationStatus = 'PUBLISHED' " +
            "AND p.moderationStatus = 'VISIBLE' " +
            "AND p.placement = 'FEATURED_PULSE' " +
            "AND p.publishedAt <= :cutoff " +
            "AND (p.promotionEndTime IS NULL OR p.promotionEndTime > :cutoff) " +
            "ORDER BY p.featuredPriority DESC, p.publishedAt DESC")
    List<PulseItem> findActiveFeaturedItems(@Param("cutoff") Instant cutoff, Pageable pageable);

    // Active public discovery items (excluding UNLISTED)
    @Query("SELECT p FROM PulseItem p WHERE p.publicationStatus = 'PUBLISHED' " +
            "AND p.moderationStatus = 'VISIBLE' " +
            "AND p.placement IN (com.mka.enums.PulsePlacement.FEATURED_PULSE, com.mka.enums.PulsePlacement.NORMAL_FEED) " +
            "AND p.publishedAt <= :cutoff " +
            "ORDER BY p.publishedAt DESC")
    Page<PulseItem> findActivePublicItems(@Param("cutoff") Instant cutoff, Pageable pageable);

    // Active public discovery items by topic (excluding UNLISTED)
    @Query("SELECT p FROM PulseItem p WHERE LOWER(p.topic) = LOWER(:topic) " +
            "AND p.publicationStatus = 'PUBLISHED' " +
            "AND p.moderationStatus = 'VISIBLE' " +
            "AND p.placement IN (com.mka.enums.PulsePlacement.FEATURED_PULSE, com.mka.enums.PulsePlacement.NORMAL_FEED) " +
            "AND p.publishedAt <= :cutoff " +
            "ORDER BY p.publishedAt DESC")
    Page<PulseItem> findActivePublicItemsByTopic(@Param("topic") String topic, @Param("cutoff") Instant cutoff, Pageable pageable);

    // Admin overview query with dynamic optional filters
    @Query("SELECT p FROM PulseItem p WHERE (:pubStatus IS NULL OR p.publicationStatus = :pubStatus) " +
            "AND (:placement IS NULL OR p.placement = :placement) " +
            "AND (:modStatus IS NULL OR p.moderationStatus = :modStatus) " +
            "AND (:topic IS NULL OR LOWER(p.topic) = LOWER(:topic)) " +
            "ORDER BY p.createdAt DESC")
    Page<PulseItem> findAdminItems(
            @Param("pubStatus") PublicationStatus pubStatus,
            @Param("placement") PulsePlacement placement,
            @Param("modStatus") ModerationStatus modStatus,
            @Param("topic") String topic,
            Pageable pageable);

    // Scheduled items lookup query
    List<PulseItem> findByPublicationStatusAndPublishedAtBefore(
            PublicationStatus publicationStatus, Instant cutoff);

    // Expiry lookup query
    List<PulseItem> findByPlacementAndPromotionEndTimeBefore(
            PulsePlacement placement, Instant cutoff);

    // Atomic publication update avoiding concurrent race conditions
    @Modifying
    @Query("UPDATE PulseItem p SET p.publicationStatus = :targetStatus WHERE p.id = :id AND p.publicationStatus = :currentStatus")
    int transitionPublicationStatus(
            @Param("id") Long id,
            @Param("currentStatus") PublicationStatus currentStatus,
            @Param("targetStatus") PublicationStatus targetStatus);

    // Atomic promotion expiry update
    @Modifying
    @Query("UPDATE PulseItem p SET p.placement = :targetPlacement, p.promotionEndTime = NULL WHERE p.id = :id AND p.placement = :currentPlacement")
    int transitionPlacement(
            @Param("id") Long id,
            @Param("currentPlacement") PulsePlacement currentPlacement,
            @Param("targetPlacement") PulsePlacement targetPlacement);

    @Modifying
    @Query("UPDATE PulseItem p SET p.likeCount = COALESCE(p.likeCount, 0) + 1 WHERE p.id = :id")
    void incrementLikeCount(@Param("id") Long id);

    @Modifying
    @Query("UPDATE PulseItem p SET p.likeCount = CASE WHEN COALESCE(p.likeCount, 0) > 0 THEN p.likeCount - 1 ELSE 0 END WHERE p.id = :id")
    void decrementLikeCount(@Param("id") Long id);

    @Modifying
    @Query("UPDATE PulseItem p SET p.commentCount = COALESCE(p.commentCount, 0) + 1 WHERE p.id = :id")
    void incrementCommentCount(@Param("id") Long id);

    @Modifying
    @Query("UPDATE PulseItem p SET p.commentCount = CASE WHEN COALESCE(p.commentCount, 0) > 0 THEN p.commentCount - 1 ELSE 0 END WHERE p.id = :id")
    void decrementCommentCount(@Param("id") Long id);

    @Modifying
    @Query("UPDATE PulseItem p SET p.takeCount = COALESCE(p.takeCount, 0) + 1 WHERE p.id = :id")
    void incrementTakeCount(@Param("id") Long id);

    @Modifying
    @Query("UPDATE PulseItem p SET p.takeCount = CASE WHEN COALESCE(p.takeCount, 0) > 0 THEN p.takeCount - 1 ELSE 0 END WHERE p.id = :id")
    void decrementTakeCount(@Param("id") Long id);
}
