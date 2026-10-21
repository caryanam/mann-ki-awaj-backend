package com.mka.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TopTopicResponse {

    private String name;
    private String label;
    private String icon;
    private long postCount;
    private String slug;
    private String targetUrl;
}
