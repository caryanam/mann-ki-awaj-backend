package com.mka.entity;

import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;

@Entity
@Table(name = "pulse_items", indexes = {
        @Index(name = "idx_pulse_feed_query", columnList = "moderation_status, publication_status, placement, published_at"),
        @Index(name = "idx_pulse_topic_placement", columnList = "topic, moderation_status, publication_status, placement, published_at"),
        @Index(name = "idx_pulse_expiry", columnList = "placement, promotion_end_time")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class PulseItem extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id", unique = true)
    private PulseCandidate candidate;

    @Column(name = "title", nullable = false, length = 500)
    private String title;

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @Column(name = "content", columnDefinition = "MEDIUMTEXT")
    private String content;

    @Column(name = "source_name", length = 100)
    private String sourceName;

    @Column(name = "source_url", length = 1000)
    private String sourceUrl;

    @Column(name = "image_url", length = 1000)
    private String imageUrl;

    @Column(name = "topic", nullable = false, length = 100)
    @Builder.Default
    private String topic = "GENERAL";

    @Column(name = "subtopic", length = 100)
    private String subtopic;

    @Enumerated(EnumType.STRING)
    @Column(name = "publication_status", nullable = false, length = 30)
    @Builder.Default
    private PublicationStatus publicationStatus = PublicationStatus.PUBLISHED;

    @Enumerated(EnumType.STRING)
    @Column(name = "placement", nullable = false, length = 30)
    @Builder.Default
    private PulsePlacement placement = PulsePlacement.FEATURED_PULSE;

    @Enumerated(EnumType.STRING)
    @Column(name = "moderation_status", nullable = false, length = 30)
    @Builder.Default
    private ModerationStatus moderationStatus = ModerationStatus.VISIBLE;

    @Column(name = "featured_priority", nullable = false)
    @Builder.Default
    private Integer featuredPriority = 0;

    @Column(name = "published_at", nullable = false)
    @Builder.Default
    private Instant publishedAt = Instant.now();

    @Column(name = "promotion_end_time")
    private Instant promotionEndTime;

    @Column(name = "like_count", nullable = false)
    @Builder.Default
    private Long likeCount = 0L;

    @Column(name = "comment_count", nullable = false)
    @Builder.Default
    private Long commentCount = 0L;

    @Column(name = "take_count", nullable = false)
    @Builder.Default
    private Long takeCount = 0L;

    public String getFormattedPulseId() {
        return getId() != null ? String.format("PULSE_%02d", getId()) : null;
    }
}
