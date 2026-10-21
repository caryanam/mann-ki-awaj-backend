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
public class UserActivityResponse {

    private String id;
    private String type;         // POST_CREATED, COMMENT_CREATED, REPLY_CREATED, POST_LIKED, POST_SAVED
    private String actionTitle;  // "Posted in General", "Commented on a discussion", etc.
    private String snippet;      // quote preview
    private String topic;        // topic slug or name
    private Long postId;
    private String targetUrl;    // navigation url e.g. /topic/GENERAL/discussion/29
    private Instant timestamp;   // real persisted timestamp
    private String iconType;     // "post", "comment", "like", "save"
}
