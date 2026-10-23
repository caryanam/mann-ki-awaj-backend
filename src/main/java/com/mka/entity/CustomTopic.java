package com.mka.entity;

import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "custom_topics", indexes = {
        @Index(name = "idx_custom_topics_name", columnList = "name")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class CustomTopic extends BaseEntity {

    @Column(name = "name", nullable = false, unique = true, length = 100)
    private String name;

    @Column(name = "label", length = 100)
    private String label;

    @Column(name = "icon", length = 20)
    @Builder.Default
    private String icon = "💡";

    @Column(name = "created_by_username", length = 100)
    private String createdByUsername;

    @Enumerated(EnumType.STRING)
    @Column(name = "parent_topic", length = 40)
    @Builder.Default
    private com.mka.enums.PostTopic parentTopic = com.mka.enums.PostTopic.GENERAL;

    @Column(name = "description", length = 300)
    private String description;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "post_count")
    @Builder.Default
    private Long postCount = 0L;
}
