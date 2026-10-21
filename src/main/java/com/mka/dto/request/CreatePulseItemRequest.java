package com.mka.dto.request;

import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePulseItemRequest {

    private Long candidateId;

    @NotBlank(message = "Title is required")
    @Size(max = 500, message = "Title cannot exceed 500 characters")
    private String title;

    private String summary;

    private String content;

    @Size(max = 100, message = "Source name cannot exceed 100 characters")
    private String sourceName;

    @Size(max = 1000, message = "Source URL cannot exceed 1000 characters")
    private String sourceUrl;

    @Size(max = 1000, message = "Image URL cannot exceed 1000 characters")
    private String imageUrl;

    @NotBlank(message = "Topic is required")
    @Size(max = 100, message = "Topic cannot exceed 100 characters")
    @Builder.Default
    private String topic = "GENERAL";

    @Size(max = 100, message = "Subtopic cannot exceed 100 characters")
    private String subtopic;

    @Builder.Default
    private PublicationStatus publicationStatus = PublicationStatus.PUBLISHED;

    @Builder.Default
    private PulsePlacement placement = PulsePlacement.FEATURED_PULSE;

    @Builder.Default
    private ModerationStatus moderationStatus = ModerationStatus.VISIBLE;

    @Builder.Default
    private Integer featuredPriority = 0;

    private Instant publishedAt;

    private Instant promotionEndTime;
}
