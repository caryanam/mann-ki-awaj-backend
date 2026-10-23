package com.mka.repository;

import com.mka.entity.Post;
import com.mka.enums.PostStatus;
import com.mka.enums.PostTopic;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PostRepository extends JpaRepository<Post, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Post p where p.id = :id and p.status = :status")
    Optional<Post> findActiveForUpdate(@org.springframework.data.repository.query.Param("id") Long id,
            @org.springframework.data.repository.query.Param("status") PostStatus status);

    Page<Post> findByStatus(PostStatus status, Pageable pageable);

    Page<Post> findByStatusAndTopicIgnoreCase(PostStatus status, String topic, Pageable pageable);

    Page<Post> findByStatusAndSubtopicIgnoreCase(PostStatus status, String subtopic, Pageable pageable);

    Page<Post> findByStatusAndIsMusicCommunityTrue(PostStatus status, Pageable pageable);

    @org.springframework.data.jpa.repository.Query("SELECT p FROM Post p WHERE p.status = :status AND (p.isMusicCommunity = true OR (p.audioUrl IS NOT NULL AND TRIM(p.audioUrl) != '') OR p.musicTrackId IS NOT NULL OR p.type = com.mka.enums.PostType.VOICE_NOTE)")
    Page<Post> findMusicCommunityPosts(@org.springframework.data.repository.query.Param("status") PostStatus status, Pageable pageable);

    Page<Post> findByPulseItemIdAndStatus(Long pulseItemId, PostStatus status, Pageable pageable);

    long countByPulseItemIdAndStatus(Long pulseItemId, PostStatus status);

    long countByPulseItemId(Long pulseItemId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Post p SET p.pulseItem = null WHERE p.pulseItem.id = :pulseItemId")
    int detachPulseItemFromPosts(@org.springframework.data.repository.query.Param("pulseItemId") Long pulseItemId);

    Page<Post> findByUserIdAndStatus(Long userId, PostStatus status, Pageable pageable);

    Optional<Post> findByIdAndStatus(Long id, PostStatus status);

    Page<Post> findByUserId(Long userId, Pageable pageable);

    long countByUserId(Long userId);

    long countByUserIdAndStatus(Long userId, PostStatus status);

    long countByUserIdAndStatusNot(Long userId, PostStatus status);

    long countByStatus(PostStatus status);

    long countByTopicIgnoreCaseAndStatus(String topic, PostStatus status);

    long countByCreatedAtAfter(java.time.Instant dateTime);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.transaction.annotation.Transactional
    int deleteByStatusAndUpdatedAtBefore(PostStatus status, java.time.Instant dateTime);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Post p SET p.likeCount = COALESCE(p.likeCount, 0) + 1 WHERE p.id = :postId")
    void incrementLikeCount(@org.springframework.data.repository.query.Param("postId") Long postId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Post p SET p.likeCount = CASE WHEN COALESCE(p.likeCount, 0) > 0 THEN p.likeCount - 1 ELSE 0 END WHERE p.id = :postId")
    void decrementLikeCount(@org.springframework.data.repository.query.Param("postId") Long postId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Post p SET p.commentCount = COALESCE(p.commentCount, 0) + 1 WHERE p.id = :postId")
    void incrementCommentCount(@org.springframework.data.repository.query.Param("postId") Long postId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Post p SET p.commentCount = CASE WHEN COALESCE(p.commentCount, 0) > 0 THEN p.commentCount - 1 ELSE 0 END WHERE p.id = :postId")
    void decrementCommentCount(@org.springframework.data.repository.query.Param("postId") Long postId);

    @org.springframework.data.jpa.repository.Query("SELECT p.topic, COUNT(p) FROM Post p WHERE p.user.id = :userId AND p.status = com.mka.enums.PostStatus.ACTIVE GROUP BY p.topic ORDER BY COUNT(p) DESC, p.topic ASC")
    java.util.List<Object[]> findTopTopicsByUserId(@org.springframework.data.repository.query.Param("userId") Long userId);

    @org.springframework.data.jpa.repository.Query("SELECT UPPER(TRIM(p.topic)), COUNT(p) FROM Post p WHERE p.status = com.mka.enums.PostStatus.ACTIVE GROUP BY UPPER(TRIM(p.topic))")
    java.util.List<Object[]> countActivePostsGroupedByTopic();

    @org.springframework.data.jpa.repository.Query("SELECT UPPER(TRIM(p.topic)), COUNT(p), COALESCE(SUM(p.likeCount), 0), COALESCE(SUM(p.commentCount), 0) FROM Post p WHERE p.status = com.mka.enums.PostStatus.ACTIVE AND p.createdAt >= :since GROUP BY UPPER(TRIM(p.topic))")
    java.util.List<Object[]> countRecentActivePostsGroupedByTopic(@org.springframework.data.repository.query.Param("since") java.time.Instant since);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT UPPER(TRIM(p.topic)) FROM Post p WHERE p.user.id = :userId AND p.status = com.mka.enums.PostStatus.ACTIVE")
    java.util.List<String> findDistinctTopicsByUserId(@org.springframework.data.repository.query.Param("userId") Long userId);

    java.util.List<Post> findTop5ByUserIdAndStatusOrderByCreatedAtDesc(Long userId, PostStatus status);
}
