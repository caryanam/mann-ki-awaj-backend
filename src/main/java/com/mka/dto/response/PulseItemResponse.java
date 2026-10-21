package com.mka.dto.response;

import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PulseItemResponse {

    private Long id;
    private String formattedId;
    private Long candidateId;
    private String title;
    private String summary;
    private String content;
    private String sourceName;
    private String sourceUrl;
    private String imageUrl;
    private String topic;
    private String subtopic;
    private PulsePlacement placement;
    private Instant publishedAt;
    private Instant promotionEndTime;
    private Long likeCount;
    private Long commentCount;
    private Long takeCount;
    private Integer featuredPriority;

    // Admin/Editorial metadata (populated for administrative endpoints)
    private PublicationStatus publicationStatus;
    private ModerationStatus moderationStatus;
    private Instant createdAt;
    private Instant updatedAt;
}
