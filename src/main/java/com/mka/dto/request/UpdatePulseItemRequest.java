package com.mka.dto.request;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdatePulseItemRequest {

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

    @Size(max = 100, message = "Topic cannot exceed 100 characters")
    private String topic;

    @Size(max = 100, message = "Subtopic cannot exceed 100 characters")
    private String subtopic;
}
