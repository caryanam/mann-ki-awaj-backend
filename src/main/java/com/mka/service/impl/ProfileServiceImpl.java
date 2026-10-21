package com.mka.service.impl;

import com.mka.dto.request.CreateProfileRequest;
import com.mka.dto.request.UpdateProfileRequest;
import com.mka.dto.response.ProfileResponse;
import com.mka.entity.Profile;
import com.mka.entity.User;
import com.mka.enums.LanguageCode;
import com.mka.exception.ResourceAlreadyExistsException;
import com.mka.exception.ResourceNotFoundException;
import com.mka.exception.UnauthorizedException;
import com.mka.exception.ValidationException;
import com.mka.mapper.ProfileMapper;
import com.mka.repository.ProfileRepository;
import com.mka.repository.UserRepository;
import com.mka.service.ProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mka.dto.response.ProfileStatsResponse;
import com.mka.repository.PostRepository;
import com.mka.repository.CommentRepository;
import com.mka.repository.PostLikeRepository;
import com.mka.repository.SavedPostRepository;
import com.mka.util.UsernameValidationUtil;

@Service
@RequiredArgsConstructor
public class ProfileServiceImpl implements ProfileService {

    private final ProfileRepository profileRepository;
    private final UserRepository userRepository;
    private final ProfileMapper profileMapper;
    private final com.mka.client.openai.OpenAIClient openAIClient;
    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final PostLikeRepository postLikeRepository;
    private final SavedPostRepository savedPostRepository;

    private String validateAndFormatLanguage(String lang) {
        if (lang == null || lang.isBlank()) {
            return "EN";
        }
        String cleanLang = lang.trim().toUpperCase();
        try {
            LanguageCode.valueOf(cleanLang);
            return cleanLang;
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("Unsupported language code: " + lang);
        }
    }

    private void validateUsernameHandle(String requestedUsername, User user) {
        // 1. Fast local dictionary & user full name token validation
        UsernameValidationUtil.validateUsername(requestedUsername, user != null ? user.getFullName() : null);

        // 2. Deep LLM AI Anonymity & Real-Name Audit
        if (openAIClient != null && openAIClient.isConfigured()) {
            com.mka.dto.response.UsernameAiCheckResult aiRes = openAIClient.validateUsernameWithAi(requestedUsername, user != null ? user.getFullName() : null);
            if (aiRes != null && !aiRes.isAllowed()) {
                throw new ValidationException(aiRes.getReason() != null ? aiRes.getReason() : "Username handle contains a real human name. Please choose a fictional or creative handle like 'captainamerica'.");
            }
        }
    }

    @Override
    @Transactional
    public ProfileResponse createProfile(Long userId, CreateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (!Boolean.TRUE.equals(user.getActive()) || Boolean.TRUE.equals(user.getDeleted())) {
            throw new UnauthorizedException("User account is inactive or deleted");
        }

        String validLang = validateAndFormatLanguage(request.getPreferredLanguage());
        String requestedUsername = UsernameValidationUtil.normalizeUsername(request.getUsername());

        validateUsernameHandle(requestedUsername, user);

        // If profile already exists, update details instead of throwing 409 Conflict
        java.util.Optional<Profile> existingProfileOpt = profileRepository.findByUser(user);
        if (existingProfileOpt.isPresent()) {
            Profile profile = existingProfileOpt.get();

            if (profileRepository.existsByUsernameIgnoreCaseAndUserIdNot(requestedUsername, userId)) {
                java.util.List<String> suggestions = UsernameValidationUtil.generateAvailableSuggestions(requestedUsername, profileRepository);
                String suggestionsStr = suggestions.isEmpty() ? "" : " Available suggestions: " + String.join(", ", suggestions.stream().map(s -> "@" + s).toList());
                throw new ResourceAlreadyExistsException("Username handle @" + requestedUsername + " is already taken." + suggestionsStr);
            }

            profile.setUsername(requestedUsername);
            profile.setBio(request.getBio() != null ? request.getBio().trim() : null);
            if (request.getAvatar() != null && !request.getAvatar().isBlank()) {
                profile.setAvatar(request.getAvatar().trim());
            }
            profile.setPreferredLanguage(validLang);

            Profile savedProfile = profileRepository.save(profile);
            return profileMapper.toResponse(savedProfile);
        }

        if (profileRepository.existsByUsernameIgnoreCase(requestedUsername)) {
            java.util.List<String> suggestions = UsernameValidationUtil.generateAvailableSuggestions(requestedUsername, profileRepository);
            String suggestionsStr = suggestions.isEmpty() ? "" : " Available suggestions: " + String.join(", ", suggestions.stream().map(s -> "@" + s).toList());
            throw new ResourceAlreadyExistsException("Username handle @" + requestedUsername + " is already taken." + suggestionsStr);
        }

        Profile profile = profileMapper.toEntity(request, user);
        profile.setUsername(requestedUsername);
        profile.setPreferredLanguage(validLang);
        profile.setUsernameChangeCount(0);
        Profile savedProfile = profileRepository.save(profile);
        return profileMapper.toResponse(savedProfile);
    }

    @Override
    @Transactional
    public ProfileResponse getMyProfile(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (!Boolean.TRUE.equals(user.getActive()) || Boolean.TRUE.equals(user.getDeleted())) {
            throw new UnauthorizedException("User account is inactive or deleted");
        }

        Profile profile = profileRepository.findByUserId(userId)
                .orElseGet(() -> profileRepository.save(
                        Profile.builder()
                                .user(user)
                                .username("anon_" + java.util.UUID.randomUUID().toString().substring(0, 8))
                                .avatar("avatar_default")
                                .preferredLanguage("EN")
                                .build()
                ));
        return profileMapper.toResponse(profile);
    }

    @Override
    @Transactional(readOnly = true)
    public ProfileResponse getProfileByUsername(String username) {
        String cleanUsername = UsernameValidationUtil.normalizeUsername(username);
        Profile profile = profileRepository.findByUsernameIgnoreCase(cleanUsername)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found with username: " + username));

        if (profile.getUser() != null && (!Boolean.TRUE.equals(profile.getUser().getActive()) || Boolean.TRUE.equals(profile.getUser().getDeleted()))) {
            throw new ResourceNotFoundException("Profile not found with username: " + username);
        }

        return profileMapper.toResponse(profile);
    }

    @Override
    @Transactional
    public ProfileResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (!Boolean.TRUE.equals(user.getActive()) || Boolean.TRUE.equals(user.getDeleted())) {
            throw new UnauthorizedException("User account is inactive or deleted");
        }

        Profile profile = profileRepository.findByUserId(userId)
                .orElseGet(() -> profileRepository.save(
                        Profile.builder()
                                .user(user)
                                .username("anon_" + java.util.UUID.randomUUID().toString().substring(0, 8))
                                .avatar("avatar_default")
                                .preferredLanguage("EN")
                                .build()
                ));

        if (request.getUsername() != null && !request.getUsername().isBlank()) {
            String newUsername = UsernameValidationUtil.normalizeUsername(request.getUsername());

            if (!newUsername.equalsIgnoreCase(profile.getUsername())) {
                // 1. Validate real human names & abusive words (Local + AI Audit)
                validateUsernameHandle(newUsername, user);

                // 2. Enforce 14-Day Cooldown (1st change from profile is free, subsequent edits require 14 days wait)
                if (profile.getUsernameChangeCount() != null && profile.getUsernameChangeCount() >= 1 && profile.getUsernameLastChangedAt() != null) {
                    java.time.LocalDateTime now = java.time.LocalDateTime.now();
                    long daysPassed = java.time.Duration.between(profile.getUsernameLastChangedAt(), now).toDays();
                    if (daysPassed < 14) {
                        long daysLeft = 14 - daysPassed;
                        throw new ValidationException("Anonymous handle can only be updated once every 14 days. You can change it again in " + daysLeft + " days.");
                    }
                }

                // 3. Check availability & generate suggestions
                if (profileRepository.existsByUsernameIgnoreCaseAndUserIdNot(newUsername, userId)) {
                    java.util.List<String> suggestions = UsernameValidationUtil.generateAvailableSuggestions(newUsername, profileRepository);
                    String suggestionsStr = suggestions.isEmpty() ? "" : " Available suggestions: " + String.join(", ", suggestions.stream().map(s -> "@" + s).toList());
                    throw new ResourceAlreadyExistsException("Username handle @" + newUsername + " is already taken." + suggestionsStr);
                }

                profile.setUsername(newUsername);
                profile.setUsernameChangeCount((profile.getUsernameChangeCount() == null ? 0 : profile.getUsernameChangeCount()) + 1);
                profile.setUsernameLastChangedAt(java.time.Instant.now());
            }
        }

        if (request.getFullName() != null && !request.getFullName().isBlank()) {
            String cleanFullName = request.getFullName().trim();
            if (cleanFullName.length() >= 2 && cleanFullName.length() <= 100) {
                user.setFullName(cleanFullName);
                userRepository.save(user);
            }
        }

        if (request.getAvatar() != null && !request.getAvatar().isBlank()) {
            profile.setAvatar(request.getAvatar().trim());
        }

        if (request.getPreferredLanguage() != null && !request.getPreferredLanguage().isBlank()) {
            profile.setPreferredLanguage(validateAndFormatLanguage(request.getPreferredLanguage()));
        }

        if (request.getBio() != null) {
            profile.setBio(request.getBio().trim());
        }

        Profile updatedProfile = profileRepository.save(profile);
        return profileMapper.toResponse(updatedProfile);
    }

    @Override
    @Transactional
    public ProfileResponse updateAvatar(Long userId, String avatar) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (!Boolean.TRUE.equals(user.getActive()) || Boolean.TRUE.equals(user.getDeleted())) {
            throw new UnauthorizedException("User account is inactive or deleted");
        }

        Profile profile = profileRepository.findByUserId(userId)
                .orElseGet(() -> profileRepository.save(
                        Profile.builder()
                                .user(user)
                                .username("anon_" + java.util.UUID.randomUUID().toString().substring(0, 8))
                                .avatar("avatar_default")
                                .preferredLanguage("EN")
                                .build()
                ));
        profile.setAvatar(avatar);
        return profileMapper.toResponse(profileRepository.save(profile));
    }

    @Override
    @Transactional
    public ProfileResponse updateLanguage(Long userId, String language) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (!Boolean.TRUE.equals(user.getActive()) || Boolean.TRUE.equals(user.getDeleted())) {
            throw new UnauthorizedException("User account is inactive or deleted");
        }

        String validLang = validateAndFormatLanguage(language);

        Profile profile = profileRepository.findByUserId(userId)
                .orElseGet(() -> profileRepository.save(
                        Profile.builder()
                                .user(user)
                                .username("anon_" + java.util.UUID.randomUUID().toString().substring(0, 8))
                                .avatar("avatar_default")
                                .preferredLanguage(validLang)
                                .build()
                ));
        profile.setPreferredLanguage(validLang);
        return profileMapper.toResponse(profileRepository.save(profile));
    }

    @Override
    @Transactional
    public void deleteProfile(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        Profile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found for user id: " + userId));
        profileRepository.delete(profile);
    }

    @Override
    @Transactional(readOnly = true)
    public com.mka.dto.response.UsernameAvailabilityResponse checkUsernameAvailability(String username, Long currentUserId) {
        String clean = UsernameValidationUtil.normalizeUsername(username);
        if (clean == null || clean.isBlank()) {
            return com.mka.dto.response.UsernameAvailabilityResponse.builder()
                    .username(clean != null ? clean : "")
                    .available(false)
                    .message("Username handle cannot be empty.")
                    .build();
        }

        // 1. Syntax, length & anonymity rules
        User currentUser = currentUserId != null ? userRepository.findById(currentUserId).orElse(null) : null;
        try {
            validateUsernameHandle(clean, currentUser);
        } catch (ValidationException ex) {
            return com.mka.dto.response.UsernameAvailabilityResponse.builder()
                    .username(clean)
                    .available(false)
                    .message(ex.getMessage())
                    .build();
        }

        // 2. Check if current user already owns this username
        if (currentUserId != null) {
            java.util.Optional<Profile> currentProfile = profileRepository.findByUserId(currentUserId);
            if (currentProfile.isPresent() && clean.equalsIgnoreCase(currentProfile.get().getUsername())) {
                return com.mka.dto.response.UsernameAvailabilityResponse.builder()
                        .username(clean)
                        .available(true)
                        .message("Username available")
                        .build();
            }
        }

        // 3. Database uniqueness check
        boolean taken;
        if (currentUserId != null) {
            taken = profileRepository.existsByUsernameIgnoreCaseAndUserIdNot(clean, currentUserId);
        } else {
            taken = profileRepository.existsByUsernameIgnoreCase(clean);
        }

        if (taken) {
            java.util.List<String> suggestions = UsernameValidationUtil.generateAvailableSuggestions(clean, profileRepository);
            return com.mka.dto.response.UsernameAvailabilityResponse.builder()
                    .username(clean)
                    .available(false)
                    .message("Username already taken")
                    .suggestions(suggestions)
                    .build();
        }

        return com.mka.dto.response.UsernameAvailabilityResponse.builder()
                .username(clean)
                .available(true)
                .message("Username available")
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public ProfileStatsResponse getMyProfileStats(Long userId) {
        long postsCount = postRepository.countByUserIdAndStatus(userId, com.mka.enums.PostStatus.ACTIVE);
        long commentsCount = commentRepository.countByUserIdAndStatus(userId, com.mka.enums.CommentStatus.ACTIVE);
        long likesCount = postLikeRepository.countActiveLikedPostsByUserId(userId);
        long bookmarksCount = savedPostRepository.countActiveSavedPostsByUserId(userId);

        return ProfileStatsResponse.builder()
                .postsCount(postsCount)
                .commentsCount(commentsCount)
                .likesCount(likesCount)
                .bookmarksCount(bookmarksCount)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<com.mka.dto.response.TopTopicResponse> getMyTopTopics(Long userId) {
        java.util.List<Object[]> rows = postRepository.findTopTopicsByUserId(userId);
        java.util.List<com.mka.dto.response.TopTopicResponse> result = new java.util.ArrayList<>();
        if (rows == null || rows.isEmpty()) {
            return result;
        }

        for (Object[] row : rows) {
            if (row == null || row.length < 2) continue;
            String topicName = row[0] != null ? row[0].toString() : "GENERAL";
            long count = ((Number) row[1]).longValue();

            String label = formatTopicLabel(topicName);
            String icon = getTopicIcon(topicName);
            String slug = topicName.toLowerCase();

            result.add(com.mka.dto.response.TopTopicResponse.builder()
                    .name(topicName)
                    .label(label)
                    .icon(icon)
                    .postCount(count)
                    .slug(slug)
                    .targetUrl("/topic/" + topicName)
                    .build());

            if (result.size() >= 3) break;
        }
        return result;
    }

    private String formatTopicLabel(String topic) {
        if (topic == null || topic.isBlank()) return "General";
        if (topic.equalsIgnoreCase("MENTAL_HEALTH")) return "Mental Health";
        if (topic.equalsIgnoreCase("LIFE_WORK") || topic.equalsIgnoreCase("LIFE")) return "Life & Work";
        if (topic.equalsIgnoreCase("GENERAL")) return "General";
        if (topic.equalsIgnoreCase("MUSIC")) return "Music";
        if (topic.equalsIgnoreCase("RELATIONSHIPS")) return "Relationships";
        if (topic.equalsIgnoreCase("MOTIVATION")) return "Motivation";
        if (topic.equalsIgnoreCase("ENTERTAINMENT")) return "Entertainment";
        if (topic.equalsIgnoreCase("POLITICS")) return "Politics";
        if (topic.equalsIgnoreCase("EXPRESSION")) return "Expression";

        String[] parts = topic.toLowerCase().split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty()) {
                if (sb.length() > 0) sb.append(" ");
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
        }
        return sb.toString();
    }

    private String getTopicIcon(String topic) {
        if (topic == null) return "🌱";
        String upper = topic.toUpperCase();
        if (upper.contains("MENTAL") || upper.contains("HEALTH")) return "🌱";
        if (upper.contains("MOTIVATION") || upper.contains("INSPIR")) return "🏆";
        if (upper.contains("LIFE") || upper.contains("WORK") || upper.contains("CAREER")) return "🌞";
        if (upper.contains("MUSIC")) return "🎵";
        if (upper.contains("LOVE") || upper.contains("RELATION")) return "❤️";
        if (upper.contains("ENTERTAIN")) return "🎬";
        if (upper.contains("POLITIC")) return "🗳️";
        if (upper.contains("EXPRESSION") || upper.contains("POET")) return "✍️";
        return "🌱";
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<com.mka.dto.response.UserActivityResponse> getMyRecentActivity(Long userId) {
        java.util.List<com.mka.dto.response.UserActivityResponse> activities = new java.util.ArrayList<>();

        // 1. Recent posts
        try {
            java.util.List<com.mka.entity.Post> recentPosts = postRepository.findTop5ByUserIdAndStatusOrderByCreatedAtDesc(userId, com.mka.enums.PostStatus.ACTIVE);
            if (recentPosts != null) {
                for (com.mka.entity.Post p : recentPosts) {
                    String snippet = p.getTitle() != null && !p.getTitle().isBlank() ? p.getTitle() : 
                        (p.getOriginalContent() != null && p.getOriginalContent().length() > 60 ? p.getOriginalContent().substring(0, 57) + "..." : p.getOriginalContent());
                    String topic = p.getTopic() != null ? p.getTopic() : "GENERAL";
                    activities.add(com.mka.dto.response.UserActivityResponse.builder()
                            .id("post-" + p.getId())
                            .type("POST_CREATED")
                            .actionTitle("Posted in " + formatTopicLabel(topic))
                            .snippet(snippet != null ? snippet : "")
                            .topic(topic)
                            .postId(p.getId())
                            .targetUrl("/topic/" + topic + "/discussion/" + p.getId())
                            .timestamp(p.getCreatedAt())
                            .iconType("post")
                            .build());
                }
            }
        } catch (Exception e) {
            // safe fallback
        }

        // 2. Recent comments
        try {
            java.util.List<com.mka.entity.Comment> recentComments = commentRepository.findTop5ByUserIdAndStatusOrderByCreatedAtDesc(userId, com.mka.enums.CommentStatus.ACTIVE);
            if (recentComments != null) {
                for (com.mka.entity.Comment c : recentComments) {
                    boolean isReply = c.getParentComment() != null;
                    String snippet = c.getOriginalContent() != null && c.getOriginalContent().length() > 60 
                            ? c.getOriginalContent().substring(0, 57) + "..." : c.getOriginalContent();
                    Long postId = c.getPost() != null ? c.getPost().getId() : null;
                    String topic = c.getPost() != null && c.getPost().getTopic() != null ? c.getPost().getTopic() : 
                                   (c.getCustomTopic() != null ? c.getCustomTopic().getName() : "GENERAL");
                    String topicDisplay = c.getCustomTopic() != null ? c.getCustomTopic().getLabel() : formatTopicLabel(topic);
                    String actionTitle = isReply ? "Replied to a comment in " + topicDisplay : "Commented in " + topicDisplay;
                    String targetUrl = postId != null ? "/topic/" + topic + "/discussion/" + postId : 
                                       (c.getCustomTopic() != null ? "/topic/" + c.getCustomTopic().getId() : "/explore");

                    activities.add(com.mka.dto.response.UserActivityResponse.builder()
                            .id("comment-" + c.getId())
                            .type(isReply ? "REPLY_CREATED" : "COMMENT_CREATED")
                            .actionTitle(actionTitle)
                            .snippet(snippet != null ? "\"" + snippet + "\"" : "")
                            .topic(topicDisplay)
                            .postId(postId)
                            .targetUrl(targetUrl)
                            .timestamp(c.getCreatedAt())
                            .iconType("comment")
                            .build());
                }
            }
        } catch (Exception e) {
            // safe fallback
        }

        // 3. Recent likes
        try {
            java.util.List<com.mka.entity.PostLike> recentLikes = postLikeRepository.findTop5ByUserIdOrderByCreatedAtDesc(userId);
            if (recentLikes != null) {
                for (com.mka.entity.PostLike pl : recentLikes) {
                    if (pl.getPost() != null && pl.getPost().getStatus() == com.mka.enums.PostStatus.ACTIVE) {
                        com.mka.entity.Post p = pl.getPost();
                        String snippet = p.getTitle() != null && !p.getTitle().isBlank() ? p.getTitle() : 
                            (p.getOriginalContent() != null && p.getOriginalContent().length() > 60 ? p.getOriginalContent().substring(0, 57) + "..." : p.getOriginalContent());
                        String topic = p.getTopic() != null ? p.getTopic() : "GENERAL";
                        java.time.Instant likeTs = pl.getCreatedAt() != null ? pl.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant() : java.time.Instant.now();
                        activities.add(com.mka.dto.response.UserActivityResponse.builder()
                                .id("like-" + pl.getId())
                                .type("POST_LIKED")
                                .actionTitle("Liked a post")
                                .snippet(snippet != null ? "\"" + snippet + "\"" : "")
                                .topic(topic)
                                .postId(p.getId())
                                .targetUrl("/topic/" + topic + "/discussion/" + p.getId())
                                .timestamp(likeTs)
                                .iconType("like")
                                .build());
                    }
                }
            }
        } catch (Exception e) {
            // safe fallback
        }

        // 4. Recent saves
        try {
            org.springframework.data.domain.Page<com.mka.entity.SavedPost> savedPage = savedPostRepository.findActiveSavedPostsByUserId(userId, org.springframework.data.domain.PageRequest.of(0, 5));
            if (savedPage != null && savedPage.hasContent()) {
                for (com.mka.entity.SavedPost sp : savedPage.getContent()) {
                    if (sp.getPost() != null && sp.getPost().getStatus() == com.mka.enums.PostStatus.ACTIVE) {
                        com.mka.entity.Post p = sp.getPost();
                        String snippet = p.getTitle() != null && !p.getTitle().isBlank() ? p.getTitle() : 
                            (p.getOriginalContent() != null && p.getOriginalContent().length() > 60 ? p.getOriginalContent().substring(0, 57) + "..." : p.getOriginalContent());
                        String topic = p.getTopic() != null ? p.getTopic() : "GENERAL";
                        java.time.Instant saveTs = sp.getCreatedAt() != null ? sp.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant() : java.time.Instant.now();
                        activities.add(com.mka.dto.response.UserActivityResponse.builder()
                                .id("save-" + sp.getId())
                                .type("POST_SAVED")
                                .actionTitle("Saved a post")
                                .snippet(snippet != null ? "\"" + snippet + "\"" : "")
                                .topic(topic)
                                .postId(p.getId())
                                .targetUrl("/topic/" + topic + "/discussion/" + p.getId())
                                .timestamp(saveTs)
                                .iconType("save")
                                .build());
                    }
                }
            }
        } catch (Exception e) {
            // safe fallback
        }

        activities.sort((a, b) -> {
            if (a.getTimestamp() == null && b.getTimestamp() == null) return 0;
            if (a.getTimestamp() == null) return 1;
            if (b.getTimestamp() == null) return -1;
            return b.getTimestamp().compareTo(a.getTimestamp());
        });

        if (activities.size() > 5) {
            return activities.subList(0, 5);
        }
        return activities;
    }
}
