package com.mka.repository;

import com.mka.entity.Comment;
import com.mka.enums.CommentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CommentRepository extends JpaRepository<Comment, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Comment c where c.id = :id and c.status = :status")
    Optional<Comment> findActiveForUpdate(@org.springframework.data.repository.query.Param("id") Long id,
            @org.springframework.data.repository.query.Param("status") CommentStatus status);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Comment c set c.likeCount = coalesce(c.likeCount, 0) + 1 where c.id = :id")
    void incrementLikeCount(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Comment c set c.likeCount = case when coalesce(c.likeCount, 0) > 0 then c.likeCount - 1 else 0 end where c.id = :id")
    void decrementLikeCount(@org.springframework.data.repository.query.Param("id") Long id);

    long countByCustomTopicIdAndStatus(Long customTopicId, CommentStatus status);

    @org.springframework.data.jpa.repository.Query("SELECT c.customTopic.id, COUNT(c) FROM Comment c WHERE c.customTopic IS NOT NULL AND c.status = com.mka.enums.CommentStatus.ACTIVE GROUP BY c.customTopic.id")
    List<Object[]> countActiveCommentsGroupedByCustomTopic();

    @org.springframework.data.jpa.repository.Query("SELECT c.customTopic.id, COUNT(c) FROM Comment c WHERE c.customTopic IS NOT NULL AND c.status = com.mka.enums.CommentStatus.ACTIVE AND c.createdAt >= :since GROUP BY c.customTopic.id")
    List<Object[]> countRecentActiveCommentsGroupedByCustomTopic(@org.springframework.data.repository.query.Param("since") java.time.Instant since);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT c.customTopic.id FROM Comment c WHERE c.user.id = :userId AND c.customTopic IS NOT NULL AND c.status = com.mka.enums.CommentStatus.ACTIVE")
    List<Long> findDistinctCustomTopicIdsByUserId(@org.springframework.data.repository.query.Param("userId") Long userId);

    Page<Comment> findByPostIdAndParentCommentIsNullAndStatus(Long postId, CommentStatus status, Pageable pageable);

    Page<Comment> findByCustomTopicIdAndParentCommentIsNullAndStatus(Long customTopicId, CommentStatus status, Pageable pageable);

    Page<Comment> findByCustomTopicIsNotNullAndParentCommentIsNullAndStatus(CommentStatus status, Pageable pageable);

    Page<Comment> findByCustomTopicNameIgnoreCaseAndParentCommentIsNullAndStatus(String topicName, CommentStatus status, Pageable pageable);

    Page<Comment> findByPulseItemIdAndParentCommentIsNullAndStatus(Long pulseItemId, CommentStatus status, Pageable pageable);

    long countByPulseItemIdAndStatus(Long pulseItemId, CommentStatus status);

    long countByPulseItemId(Long pulseItemId);

    @org.springframework.data.jpa.repository.Query("SELECT c.id FROM Comment c WHERE c.pulseItem.id = :pulseItemId")
    List<Long> findIdsByPulseItemId(@org.springframework.data.repository.query.Param("pulseItemId") Long pulseItemId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Comment c SET c.parentComment = null WHERE c.pulseItem.id = :pulseItemId")
    void detachParentCommentForPulseItem(@org.springframework.data.repository.query.Param("pulseItemId") Long pulseItemId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("DELETE FROM Comment c WHERE c.pulseItem.id = :pulseItemId")
    void deleteByPulseItemId(@org.springframework.data.repository.query.Param("pulseItemId") Long pulseItemId);

    List<Comment> findByParentCommentIdAndStatus(Long parentCommentId, CommentStatus status);

    List<Comment> findByParentCommentIdInAndStatus(java.util.Collection<Long> parentCommentIds, CommentStatus status);

    Optional<Comment> findByIdAndStatus(Long id, CommentStatus status);

    long countByPostIdAndStatus(Long postId, CommentStatus status);

    long countByParentCommentIdAndStatus(Long parentCommentId, CommentStatus status);

    Page<Comment> findByUserId(Long userId, Pageable pageable);

    Page<Comment> findByUserIdAndStatus(Long userId, CommentStatus status, Pageable pageable);

    long countByUserIdAndStatus(Long userId, CommentStatus status);

    List<Comment> findTop5ByUserIdAndStatusOrderByCreatedAtDesc(Long userId, CommentStatus status);

    Page<Comment> findByStatus(CommentStatus status, Pageable pageable);
}
