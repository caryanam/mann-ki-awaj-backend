package com.mka.dto.request;

import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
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
public class ApproveCandidateRequest {

    @Size(max = 500, message = "Title cannot exceed 500 characters")
    private String title;

    private String summary;

    private String content;

    @Size(max = 50, message = "Category cannot exceed 50 characters")
    private String category;

    @Size(max = 100, message = "Topic cannot exceed 100 characters")
    private String topic;

    @Size(max = 100, message = "Subtopic cannot exceed 100 characters")
    private String subtopic;

    @Size(max = 1000, message = "Image URL cannot exceed 1000 characters")
    private String imageUrl;

    private PulsePlacement placement;

    private PublicationStatus publicationStatus;

    private Instant scheduledTime;

    private Integer featuredPriority;

    private Instant promotionEndTime;
}
