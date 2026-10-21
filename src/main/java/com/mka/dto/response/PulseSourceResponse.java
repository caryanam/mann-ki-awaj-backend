package com.mka.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PulseSourceResponse {

    private Long id;
    private String name;
    private String feedUrl;
    private String siteUrl;
    private String category;
    private Boolean isActive;
    private Instant lastFetchedAt;
    private Instant createdAt;
    private Instant updatedAt;
}
