package com.mka.dto.response;

import com.mka.enums.PublicationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PulseCandidateResponse {

    private Long id;
    private Long sourceId;
    private String sourceName;
    private String category;
    private String title;
    private String summary;
    private String content;
    private String sourceUrl;
    private String imageUrl;
    private Instant publishedAt;
    private PublicationStatus status;
    private Instant createdAt;
}
