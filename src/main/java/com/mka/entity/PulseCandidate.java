package com.mka.entity;

import com.mka.enums.PublicationStatus;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;

@Entity
@Table(name = "pulse_candidates", indexes = {
        @Index(name = "idx_candidate_status_published", columnList = "status, published_at"),
        @Index(name = "idx_candidate_url_hash", columnList = "source_url_hash"),
        @Index(name = "idx_candidate_category_status", columnList = "category, status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class PulseCandidate extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_id", nullable = false)
    private PulseSource source;

    @Column(name = "title", nullable = false, length = 500)
    private String title;

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @Column(name = "content", columnDefinition = "MEDIUMTEXT")
    private String content;

    @Column(name = "source_url", nullable = false, length = 1000)
    private String sourceUrl;

    @Column(name = "source_url_hash", nullable = false, unique = true, length = 64)
    private String sourceUrlHash;

    @Column(name = "image_url", length = 1000)
    private String imageUrl;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "category", length = 50)
    @Builder.Default
    private String category = "GENERAL_NEWS";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    @Builder.Default
    private PublicationStatus status = PublicationStatus.PENDING_REVIEW;
}
