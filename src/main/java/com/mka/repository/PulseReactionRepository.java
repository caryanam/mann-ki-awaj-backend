package com.mka.repository;

import com.mka.entity.PulseReaction;
import com.mka.enums.ReactionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PulseReactionRepository extends JpaRepository<PulseReaction, Long> {

    Optional<PulseReaction> findByPulseItemIdAndUserId(Long pulseItemId, Long userId);

    List<PulseReaction> findByPulseItemId(Long pulseItemId);

    List<PulseReaction> findByUserIdAndPulseItemIdIn(Long userId, Collection<Long> pulseItemIds);

    boolean existsByPulseItemIdAndUserId(Long pulseItemId, Long userId);

    long countByPulseItemId(Long pulseItemId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("DELETE FROM PulseReaction r WHERE r.pulseItem.id = :pulseItemId")
    void deleteByPulseItemId(@Param("pulseItemId") Long pulseItemId);

    interface PulseReactionCountProjection {
        Long getPulseItemId();
        ReactionType getReactionType();
        Long getCount();
    }

    @Query("SELECT r.pulseItem.id AS pulseItemId, r.reactionType AS reactionType, COUNT(r) AS count " +
            "FROM PulseReaction r WHERE r.pulseItem.id IN :pulseItemIds " +
            "GROUP BY r.pulseItem.id, r.reactionType")
    List<PulseReactionCountProjection> findReactionCountsByPulseItemIdIn(
            @Param("pulseItemIds") Collection<Long> pulseItemIds);
}
