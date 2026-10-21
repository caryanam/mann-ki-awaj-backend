package com.mka.pulse.ranking;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PulseEngagementMetrics {

    private Long likes;
    private Long comments;
    private Long takes;
    private Integer featuredPriority;
    private Instant publishedAt;
}
