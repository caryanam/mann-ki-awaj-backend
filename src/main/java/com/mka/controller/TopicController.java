package com.mka.controller;

import com.mka.entity.CustomTopic;
import com.mka.repository.CustomTopicRepository;
import com.mka.repository.CommentRepository;
import com.mka.repository.PostRepository;
import com.mka.enums.CommentStatus;
import com.mka.enums.PostStatus;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mka.enums.PostTopic;

import com.mka.entity.Profile;
import com.mka.entity.User;
import com.mka.repository.ProfileRepository;
import com.mka.repository.UserRepository;
import com.mka.util.PrincipalUtils;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/topics")
@RequiredArgsConstructor
public class TopicController {

    private final CustomTopicRepository customTopicRepository;
    private final CommentRepository commentRepository;
    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PostRepository postRepository;

    @org.springframework.cache.annotation.Cacheable("topicStats")
    @GetMapping("/stats")
    public ResponseEntity<Map<String, Object>> getTopicStats(
            @AuthenticationPrincipal Object principalObj) {
        Instant sevenDaysAgo = Instant.now().minus(7, ChronoUnit.DAYS);

        // 1. Post counts per topic across DB
        List<Object[]> postCounts = postRepository.countActivePostsGroupedByTopic();
        Map<String, Long> discussionCounts = new HashMap<>();
        if (postCounts != null) {
            for (Object[] row : postCounts) {
                if (row != null && row.length >= 2 && row[0] != null) {
                    String topic = String.valueOf(row[0]).trim().toUpperCase();
                    Long count = ((Number) row[1]).longValue();
                    discussionCounts.put(topic, count);
                }
            }
        }

        // 2. Custom topic names (defaulting to 0 if no posts)
        List<CustomTopic> allCustomTopics = customTopicRepository.findAll();
        Map<Long, CustomTopic> customTopicMap = new HashMap<>();
        if (allCustomTopics != null) {
            for (CustomTopic ct : allCustomTopics) {
                customTopicMap.put(ct.getId(), ct);
                String cName = ct.getName() != null ? ct.getName().trim().toUpperCase() : null;
                if (cName != null && !discussionCounts.containsKey(cName)) {
                    discussionCounts.put(cName, 0L);
                }
            }
        }

        // 3. Recent activity scores (last 7 days) from real posts
        Map<String, Long> activityScores = new HashMap<>();
        List<Object[]> recentPosts = postRepository.countRecentActivePostsGroupedByTopic(sevenDaysAgo);
        if (recentPosts != null) {
            for (Object[] row : recentPosts) {
                if (row != null && row.length >= 4 && row[0] != null) {
                    String topic = String.valueOf(row[0]).trim().toUpperCase();
                    long count = ((Number) row[1]).longValue();
                    long likes = ((Number) row[2]).longValue();
                    long comments = ((Number) row[3]).longValue();
                    long score = (count * 3L) + (comments * 2L) + likes;
                    activityScores.put(topic, score);
                }
            }
        }

        // 4. Logged in user participated topics (for suggested logic)
        List<String> userParticipatedTopics = new ArrayList<>();
        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email != null) {
            User user = userRepository.findByEmail(email).orElse(null);
            if (user != null) {
                List<String> userPostTopics = postRepository.findDistinctTopicsByUserId(user.getId());
                if (userPostTopics != null) {
                    for (String ut : userPostTopics) {
                        if (ut != null && !ut.isBlank()) {
                            userParticipatedTopics.add(ut.trim().toUpperCase());
                        }
                    }
                }
                List<Long> userCtIds = commentRepository.findDistinctCustomTopicIdsByUserId(user.getId());
                if (userCtIds != null) {
                    for (Long ctId : userCtIds) {
                        CustomTopic ct = customTopicMap.get(ctId);
                        if (ct != null && ct.getName() != null) {
                            userParticipatedTopics.add(ct.getName().trim().toUpperCase());
                        }
                    }
                }
            }
        }

        Map<String, Object> data = new HashMap<>();
        data.put("counts", discussionCounts);
        data.put("scores", activityScores);
        data.put("userParticipatedTopics", userParticipatedTopics);

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", data);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getMyTopics(
            @AuthenticationPrincipal Object principalObj,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            Map<String, Object> err = new HashMap<>();
            err.put("success", false);
            err.put("message", "Authentication required");
            return ResponseEntity.status(org.springframework.http.HttpStatus.UNAUTHORIZED).body(err);
        }

        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            Map<String, Object> err = new HashMap<>();
            err.put("success", false);
            err.put("message", "User not found");
            return ResponseEntity.status(org.springframework.http.HttpStatus.NOT_FOUND).body(err);
        }

        Profile profile = profileRepository.findByUser(user).orElse(null);
        String username = profile != null && profile.getUsername() != null ? profile.getUsername() : user.getUsername();
        String cleanUsername = username != null ? username.replace("@", "").trim() : "";

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize);
        Page<CustomTopic> topicPage = customTopicRepository.findByCreatedByUsernameClean(cleanUsername, pageable);
        List<CustomTopic> topics = topicPage.getContent();

        Map<String, Long> postCountsMap = getActivePostCountsMap();

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", topics.stream().map(topic -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", topic.getId());
            item.put("name", topic.getName());
            item.put("label", topic.getLabel());
            item.put("icon", topic.getIcon());
            item.put("createdByUsername", topic.getCreatedByUsername());
            item.put("parentTopic", topic.getParentTopic());
            item.put("createdAt", topic.getCreatedAt());
            item.put("description", topic.getDescription());
            item.put("imageUrl", topic.getImageUrl());
            long postCount = postCountsMap.getOrDefault(topic.getName() != null ? topic.getName().trim().toUpperCase() : "", 0L);
            item.put("postCount", postCount);
            item.put("commentCount", 0L);
            return item;
        }).toList());
        response.put("totalElements", topicPage.getTotalElements());
        response.put("totalPages", topicPage.getTotalPages());
        response.put("currentPage", topicPage.getNumber());
        response.put("pageSize", topicPage.getSize());
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> getAllTopics(
            @RequestParam(required = false) PostTopic parentTopic,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {

        List<CustomTopic> topics;
        long totalElements;
        int totalPages;
        int currentPage = page != null ? Math.max(0, page) : 0;
        int pageSize = size != null ? Math.min(Math.max(1, size), 100) : 20;

        if (page != null || size != null) {
            Pageable pageable = PageRequest.of(currentPage, pageSize, Sort.by("label").ascending());
            Page<CustomTopic> topicPage = parentTopic == null
                    ? customTopicRepository.findAll(pageable)
                    : customTopicRepository.findByParentTopic(parentTopic, pageable);
            topics = topicPage.getContent();
            totalElements = topicPage.getTotalElements();
            totalPages = topicPage.getTotalPages();
        } else {
            topics = parentTopic == null
                    ? customTopicRepository.findAll()
                    : customTopicRepository.findByParentTopicOrderByLabelAsc(parentTopic);
            totalElements = topics.size();
            totalPages = 1;
        }

        Map<String, Long> postCountsMap = getActivePostCountsMap();

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", topics.stream().map(topic -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", topic.getId());
            item.put("name", topic.getName());
            item.put("label", topic.getLabel());
            item.put("icon", topic.getIcon());
            item.put("createdByUsername", topic.getCreatedByUsername());
            item.put("parentTopic", topic.getParentTopic());
            item.put("createdAt", topic.getCreatedAt());
            item.put("description", topic.getDescription());
            item.put("imageUrl", topic.getImageUrl());
            long postCount = postCountsMap.getOrDefault(topic.getName() != null ? topic.getName().trim().toUpperCase() : "", 0L);
            item.put("postCount", postCount);
            item.put("commentCount", 0L);
            return item;
        }).toList());
        response.put("totalElements", totalElements);
        response.put("totalPages", totalPages);
        response.put("currentPage", currentPage);
        response.put("pageSize", pageSize);
        return ResponseEntity.ok(response);
    }

    @org.springframework.cache.annotation.Cacheable("parentTopics")
    @GetMapping("/parents")
    public ResponseEntity<Map<String, Object>> getParentTopics() {
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", List.of(
                PostTopic.FEELINGS.name(),
                PostTopic.EXPRESSION.name(),
                PostTopic.LIFE_WORK.name(),
                PostTopic.SOCIETY_POLITICS.name(),
                PostTopic.ENTERTAINMENT.name(),
                PostTopic.SPORTS.name(),
                PostTopic.GENERAL.name()
        ));
        return ResponseEntity.ok(response);
    }

    @org.springframework.cache.annotation.CacheEvict(value = "topicStats", allEntries = true)
    @PostMapping
    public ResponseEntity<Map<String, Object>> createTopic(@RequestBody TopicRequest request) {
        if (request == null || request.getName() == null || request.getName().trim().isEmpty()) {
            Map<String, Object> err = new HashMap<>();
            err.put("success", false);
            err.put("message", "Topic name is required");
            return ResponseEntity.badRequest().body(err);
        }

        String cleanName = request.getName().trim().toUpperCase().replaceAll("[^A-Z0-9_]", "");
        String icon = request.getIcon() != null && !request.getIcon().trim().isEmpty() ? request.getIcon().trim() : "💡";

        CustomTopic existing = customTopicRepository.findByNameIgnoreCase(cleanName).orElse(null);
        if (existing != null) {
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", existing);
            return ResponseEntity.ok(response);
        }

        CustomTopic topic = CustomTopic.builder()
                .name(cleanName)
                .label(request.getLabel() != null && !request.getLabel().trim().isEmpty() ? request.getLabel().trim() : cleanName.replace("_", " "))
                .icon(icon)
                .description(request.getDescription())
                .imageUrl(normalizeImageUrl(request.getImageUrl()))
                .createdByUsername(request.getCreatedByUsername() != null ? request.getCreatedByUsername() : "@anonymous")
                .parentTopic(request.getParentTopic() != null ? request.getParentTopic() : PostTopic.GENERAL)
                .build();

        CustomTopic saved = customTopicRepository.save(topic);

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", saved);
        return ResponseEntity.ok(response);
    }

    private Map<String, Long> getActivePostCountsMap() {
        List<Object[]> postCounts = postRepository.countActivePostsGroupedByTopic();
        Map<String, Long> map = new HashMap<>();
        if (postCounts != null) {
            for (Object[] row : postCounts) {
                if (row != null && row.length >= 2 && row[0] != null) {
                    String topic = String.valueOf(row[0]).trim().toUpperCase();
                    Long count = ((Number) row[1]).longValue();
                    map.put(topic, count);
                }
            }
        }
        return map;
    }

    private String normalizeImageUrl(String url) {
        if (url == null || url.isBlank()) return null;
        String trimmed = url.trim();
        int uploadsIdx = trimmed.indexOf("/uploads/");
        if (uploadsIdx != -1) {
            return trimmed.substring(uploadsIdx);
        }
        return trimmed;
    }

    @Data
    public static class TopicRequest {
        private String name;
        private String label;
        private String icon;
        private String createdByUsername;
        private PostTopic parentTopic;
        private String description;
        private String imageUrl;
    }
}
