package com.mka.pulse.ingestion;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParsedPulseArticle {

    private String title;
    private String summary;
    private String content;
    private String sourceUrl;
    private String sourceUrlHash;
    private String imageUrl;
    private Instant publishedAt;
}
