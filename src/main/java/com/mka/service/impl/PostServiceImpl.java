package com.mka.service.impl;

import com.mka.dto.request.CreatePostRequest;
import com.mka.dto.request.UpdatePostRequest;
import com.mka.dto.response.PostResponse;
import com.mka.entity.Comment;
import com.mka.entity.Post;
import com.mka.entity.Profile;
import com.mka.entity.PulseItem;
import com.mka.entity.User;
import com.mka.enums.CommentStatus;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PostStatus;
import com.mka.enums.PostTopic;
import com.mka.enums.PostType;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import com.mka.enums.ReactionType;
import com.mka.exception.ResourceNotFoundException;
import com.mka.repository.CommentLikeRepository;
import com.mka.repository.CommentReactionRepository;
import com.mka.repository.CommentRepository;
import com.mka.repository.CustomTopicRepository;
import com.mka.repository.MusicTrackRepository;
import com.mka.repository.PostLikeRepository;

import com.mka.repository.PostReactionRepository;
import com.mka.repository.PostRepository;
import com.mka.repository.ProfileRepository;
import com.mka.repository.PulseItemRepository;
import com.mka.repository.PulseReactionRepository;
import com.mka.repository.SavedPostRepository;
import com.mka.repository.UserRepository;
import com.mka.service.AiService;
import com.mka.service.PostService;
import com.mka.translation.dto.TranslationResponse;
import com.mka.translation.service.TranslationService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PostServiceImpl implements PostService {

    private static final Logger log = LoggerFactory.getLogger(PostServiceImpl.class);

    private final PostRepository postRepository;
    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PostLikeRepository postLikeRepository;
    private final PostReactionRepository postReactionRepository;
    private final SavedPostRepository savedPostRepository;
    private final AiService aiService;
    private final TranslationService translationService;
    private final CustomTopicRepository customTopicRepository;
    private final CommentRepository commentRepository;
    private final CommentReactionRepository commentReactionRepository;
    private final CommentLikeRepository commentLikeRepository;
    private final MusicTrackRepository musicTrackRepository;
    private final PulseItemRepository pulseItemRepository;
    private final PulseReactionRepository pulseReactionRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.transaction.support.TransactionTemplate transactionTemplate =
            new org.springframework.transaction.support.TransactionTemplate(
                    new org.springframework.transaction.support.AbstractPlatformTransactionManager() {
                        @Override
                        protected Object doGetTransaction() { return new Object(); }
                        @Override
                        protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {}
                        @Override
                        protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {}
                        @Override
                        protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus status) {}
                    });


    @Override
    public PostResponse createPost(String email, CreatePostRequest request) {
        validatePostContent(request);

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        if (!Boolean.TRUE.equals(user.getActive())) {
            throw new IllegalArgumentException("Your account has been permanently suspended due to repeated violations.");
        }
        if (user.getMutedUntil() != null && java.time.Instant.now().isBefore(user.getMutedUntil())) {
            throw new IllegalArgumentException("Your account is currently restricted from creating new posts for 48 hours due to a safety warning.");
        }

        Profile profile = profileRepository.findByUser(user).orElse(null);
        String avatar = profile != null && profile.getAvatar() != null ? profile.getAvatar() : "avatar_default";
        String preferredLang = profile != null && profile.getPreferredLanguage() != null ? profile.getPreferredLanguage() : "EN";
        String handle = resolveSafeDisplayUsername(profile, null, user);

        String rawContent = request.getContent() != null ? request.getContent().trim() : "";
        String originalLang = detectTextLanguage(rawContent, request.getOriginalLanguage(), preferredLang);

        StringBuilder fullPostTextBuilder = new StringBuilder();
        if (request.getTitle() != null && !request.getTitle().isBlank()) {
            fullPostTextBuilder.append("Title: ").append(request.getTitle()).append("\n");
        }
        if (request.getSummary() != null && !request.getSummary().isBlank()) {
            fullPostTextBuilder.append("Summary: ").append(request.getSummary()).append("\n");
        }
        if (!rawContent.isBlank()) {
            fullPostTextBuilder.append("Content: ").append(rawContent).append("\n");
        }
        if (request.getDescription() != null && !request.getDescription().isBlank()) {
            fullPostTextBuilder.append("Description: ").append(request.getDescription()).append("\n");
        }
        String fullPostText = fullPostTextBuilder.toString().trim();

        // 1. Moderate content OUTSIDE the database transaction to prevent pool starvation
        if (!fullPostText.isBlank()) {
            aiService.moderateContent(user, fullPostText, "POST");
        }

        // 2. Short database transaction for persistence
        return transactionTemplate.execute(status -> persistPost(user, profile, avatar, preferredLang, handle, rawContent, originalLang, request));
    }

    @Transactional
    public PostResponse persistPost(User user, Profile profile, String avatar, String preferredLang,
                                   String handle, String rawContent, String originalLang, CreatePostRequest request) {
        String reqTopic = request.getTopic() != null ? request.getTopic().trim() : null;
        String reqSubtopic = request.getSubtopic() != null ? request.getSubtopic().trim() : null;

        if ((reqTopic == null || reqTopic.isBlank()) && !rawContent.isBlank()) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("#([A-Z0-9_]+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(rawContent);
            if (m.find()) {
                reqTopic = m.group(1).toUpperCase();
            }
        }

        String finalTopic = (reqTopic != null && !reqTopic.isBlank()) ? reqTopic.toUpperCase().replaceAll("[^A-Z0-9_]", "") : "GENERAL";
        String finalSubtopic = (reqSubtopic != null && !reqSubtopic.isBlank()) ? reqSubtopic.toUpperCase().replaceAll("[^A-Z0-9_]", "") : null;

        if (!finalTopic.isEmpty() && !finalTopic.equals("GENERAL")) {
            com.mka.entity.CustomTopic topicEntity = customTopicRepository.findByNameIgnoreCase(finalTopic).orElse(null);
            if (topicEntity == null) {
                topicEntity = com.mka.entity.CustomTopic.builder()
                        .name(finalTopic)
                        .label(finalTopic.replace("_", " "))
                        .icon("💡")
                        .createdByUsername(handle)
                        .postCount(1L)
                        .build();
            } else {
                topicEntity.setPostCount((topicEntity.getPostCount() != null ? topicEntity.getPostCount() : 0L) + 1L);
            }
            customTopicRepository.save(topicEntity);
        }

        boolean isMusicCommunity = Boolean.TRUE.equals(request.getIsMusicCommunity());
        String resolvedAudioUrl = request.getAudioUrl();
        if (isMusicCommunity) {
            boolean hasAudio = resolvedAudioUrl != null && !resolvedAudioUrl.trim().isBlank();
            boolean hasTrack = request.getMusicTrackId() != null;
            if (!hasAudio && !hasTrack) {
                throw new IllegalArgumentException("Music Community posts require a valid audio attachment, recorded voice note, or linked music track.");
            }
            if (hasTrack) {
                com.mka.entity.MusicTrack linkedTrack = musicTrackRepository.findByIdAndStatus(request.getMusicTrackId(), com.mka.enums.MusicTrackStatus.PUBLISHED)
                        .orElseThrow(() -> new IllegalArgumentException("Linked music track was not found or is not currently published."));
                if (!hasAudio && linkedTrack.getAudioStorageKey() != null) {
                    resolvedAudioUrl = "/media/music/audio/" + linkedTrack.getAudioStorageKey();
                }
            }
        }

        PulseItem pulseItem = null;
        if (request.getPulseItemId() != null) {
            pulseItem = pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                    request.getPulseItemId(), PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE)
                    .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found or not available for takes: " + request.getPulseItemId()));
            if (pulseItem.getPublishedAt() != null && pulseItem.getPublishedAt().isAfter(java.time.Instant.now())) {
                throw new ResourceNotFoundException("Pulse item not found or not available for takes: " + request.getPulseItemId());
            }

            // Retry/idempotency protection: if identical take content already posted by this user in last 15 seconds, return it
            java.time.Instant recentCutoff = java.time.Instant.now().minusSeconds(15);
            List<Post> recentTakes = postRepository.findByPulseItemIdAndStatus(pulseItem.getId(), PostStatus.ACTIVE, PageRequest.of(0, 10)).getContent();
            for (Post existingTake : recentTakes) {
                if (existingTake.getUser() != null && existingTake.getUser().getId().equals(user.getId())
                        && Objects.equals(existingTake.getOriginalContent(), request.getContent())
                        && existingTake.getCreatedAt() != null && existingTake.getCreatedAt().isAfter(recentCutoff)) {
                    return mapPostToResponse(existingTake, user, preferredLang);
                }
            }
        }

        PostType finalType = request.getType();
        if (finalType == null || finalType == PostType.TEXT) {
            if (request.getImageUrl() != null && !request.getImageUrl().trim().isBlank()) {
                finalType = PostType.IMAGE;
            } else if (resolvedAudioUrl != null && !resolvedAudioUrl.trim().isBlank()) {
                finalType = PostType.VOICE_NOTE;
            } else {
                finalType = PostType.TEXT;
            }
        }

        Post post = Post.builder()
                .user(user)
                .pulseItem(pulseItem)
                .username(handle)
                .title(request.getTitle())
                .summary(request.getSummary())
                .caption(request.getCaption())
                .description(request.getDescription())
                .authorAvatar(avatar)
                .originalContent(rawContent)
                .originalLanguage(originalLang)
                .topic(finalTopic)
                .subtopic(finalSubtopic)
                .type(finalType)
                .imageUrl(request.getImageUrl())
                .audioUrl(resolvedAudioUrl)
                .isMusicCommunity(isMusicCommunity)
                .musicTrackId(request.getMusicTrackId())
                .movieName(request.getMovieName())
                .movieRating(request.getMovieRating())
                .isSpoiler(request.getIsSpoiler())
                .mood(request.getMood())
                .likeCount(0L)
                .commentCount(0L)
                .status(PostStatus.ACTIVE)
                .build();

        Post savedPost = postRepository.save(post);

        if (pulseItem != null) {
            pulseItemRepository.incrementTakeCount(pulseItem.getId());
        }

        return mapPostToResponse(savedPost, user, preferredLang);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PostResponse> getFeed(String email, String topic, String community, Pageable pageable) {
        User user = email != null ? userRepository.findByEmail(email).orElse(null) : null;
        Profile profile = user != null ? profileRepository.findByUser(user).orElse(null) : null;
        String userLang = profile != null && profile.getPreferredLanguage() != null ? profile.getPreferredLanguage() : "EN";

        long requestedEnd = pageable.getOffset() + pageable.getPageSize();
        int candidateSize = (int) Math.min(Integer.MAX_VALUE, requestedEnd);
        Pageable candidatePageable = PageRequest.of(0, Math.max(candidateSize, 1), pageable.getSort());

        boolean isMusicFeed = community != null && community.trim().equalsIgnoreCase("MUSIC");

        Page<Post> posts;
        if (isMusicFeed) {
            posts = postRepository.findMusicCommunityPosts(PostStatus.ACTIVE, candidatePageable);
        } else if (topic != null && !topic.isBlank()) {
            Page<Post> mainTopicPosts = postRepository.findByStatusAndTopicIgnoreCase(PostStatus.ACTIVE, topic.trim(), candidatePageable);
            if (mainTopicPosts.hasContent()) {
                posts = mainTopicPosts;
            } else {
                posts = postRepository.findByStatusAndSubtopicIgnoreCase(PostStatus.ACTIVE, topic.trim(), candidatePageable);
            }
        } else {
            posts = postRepository.findByStatus(PostStatus.ACTIVE, candidatePageable);
        }

        Page<Comment> topicOpinions = (isMusicFeed || topic == null || topic.isBlank())
                ? Page.empty(candidatePageable)
                : commentRepository.findByCustomTopicNameIgnoreCaseAndParentCommentIsNullAndStatus(
                        topic.trim(), CommentStatus.ACTIVE, candidatePageable);

        Page<PulseItem> pulseItems;
        if (isMusicFeed) {
            pulseItems = Page.empty(candidatePageable);
        } else if (topic != null && !topic.isBlank()) {
            pulseItems = pulseItemRepository.findByTopicIgnoreCaseAndPublicationStatusAndPlacementAndModerationStatusAndPublishedAtBefore(
                    topic.trim(),
                    PublicationStatus.PUBLISHED,
                    PulsePlacement.NORMAL_FEED,
                    ModerationStatus.VISIBLE,
                    Instant.now(),
                    candidatePageable);
        } else {
            pulseItems = pulseItemRepository.findByPublicationStatusAndPlacementAndModerationStatusAndPublishedAtBefore(
                    PublicationStatus.PUBLISHED,
                    PulsePlacement.NORMAL_FEED,
                    ModerationStatus.VISIBLE,
                    Instant.now(),
                    candidatePageable);
        }
        if (pulseItems == null) {
            pulseItems = Page.empty(candidatePageable);
        }

        if (posts.isEmpty() && topicOpinions.isEmpty() && pulseItems.isEmpty()) {
            return Page.empty(pageable);
        }

        List<Long> postIds = posts.getContent().stream().map(Post::getId).toList();
        List<Long> authorUserIds = posts.getContent().stream()
                .filter(p -> p.getUser() != null && p.getUser().getId() != null)
                .map(p -> p.getUser().getId())
                .distinct()
                .toList();

        // 1. Batch profiles for post authors
        Map<Long, Profile> profileByUserIdMap = authorUserIds.isEmpty()
                ? Collections.emptyMap()
                : profileRepository.findByUserIdIn(authorUserIds).stream()
                .filter(p -> p.getUser() != null && p.getUser().getId() != null)
                .collect(Collectors.toMap(p -> p.getUser().getId(), p -> p, (p1, p2) -> p1));

        // 2. Batch reaction counts per post
        List<PostReactionRepository.PostReactionCountProjection> reactionCountProjections =
                postReactionRepository.findReactionCountsByPostIdIn(postIds);
        Map<Long, Map<ReactionType, Long>> reactionCountsByPostIdMap = new HashMap<>();
        for (PostReactionRepository.PostReactionCountProjection proj : reactionCountProjections) {
            if (proj.getPostId() != null && proj.getReactionType() != null && proj.getCount() != null && proj.getCount() > 0) {
                reactionCountsByPostIdMap
                        .computeIfAbsent(proj.getPostId(), k -> new EnumMap<>(ReactionType.class))
                        .put(proj.getReactionType(), proj.getCount());
            }
        }

        // 3. Batch user-specific reactions, likes, and saved posts (only if user != null)
        Map<Long, ReactionType> userReactionByPostIdMap = Collections.emptyMap();
        Set<Long> likedPostIdsSet = Collections.emptySet();
        Set<Long> savedPostIdsSet = Collections.emptySet();

        if (user != null) {
            List<com.mka.entity.PostReaction> userReactions = postReactionRepository.findByUserIdAndPostIdIn(user.getId(), postIds);
            userReactionByPostIdMap = userReactions.stream()
                    .filter(r -> r.getPost() != null && r.getPost().getId() != null && r.getReactionType() != null)
                    .collect(Collectors.toMap(r -> r.getPost().getId(), com.mka.entity.PostReaction::getReactionType, (r1, r2) -> r1));

            List<Long> likedPostIds = postLikeRepository.findLikedPostIdsByUserIdAndPostIdIn(user.getId(), postIds);
            likedPostIdsSet = new HashSet<>(likedPostIds);

            List<Long> savedPostIds = savedPostRepository.findSavedPostIdsByUserIdAndPostIdIn(user.getId(), postIds);
            savedPostIdsSet = new HashSet<>(savedPostIds);
        }

        final User currentUser = user;
        final String targetLanguage = userLang;
        final Map<Long, Profile> finalProfiles = profileByUserIdMap;
        final Map<Long, Map<ReactionType, Long>> finalReactionCounts = reactionCountsByPostIdMap;
        final Map<Long, ReactionType> finalUserReactions = userReactionByPostIdMap;
        final Set<Long> finalLikedPosts = likedPostIdsSet;
        final Set<Long> finalSavedPosts = savedPostIdsSet;

        List<PostResponse> combined = new ArrayList<>(posts.getNumberOfElements() + topicOpinions.getNumberOfElements() + pulseItems.getNumberOfElements());
        combined.addAll(posts.map(p -> mapPostToResponseBatch(
                p,
                currentUser,
                targetLanguage,
                finalProfiles.get(p.getUser() != null ? p.getUser().getId() : null),
                finalReactionCounts.getOrDefault(p.getId(), Collections.emptyMap()),
                finalUserReactions.get(p.getId()),
                finalLikedPosts.contains(p.getId()),
                finalSavedPosts.contains(p.getId())
        )).getContent());
        combined.addAll(mapTopicOpinionsToFeed(topicOpinions.getContent(), user, userLang));
        combined.addAll(mapPulseItemsToFeed(pulseItems.getContent(), user, userLang));

        Map<String, PostResponse> distinctByFeedItemId = new java.util.LinkedHashMap<>();
        for (PostResponse item : combined) {
            distinctByFeedItemId.putIfAbsent(item.getFeedItemId(), item);
        }
        List<PostResponse> distinctCombined = new ArrayList<>(distinctByFeedItemId.values());

        Comparator<PostResponse> newestFirst = Comparator
                .comparing(PostResponse::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(PostResponse::getFeedItemId, Comparator.nullsLast(Comparator.reverseOrder()));
        if (pageable.getSort().getOrderFor("createdAt") != null
                && pageable.getSort().getOrderFor("createdAt").isAscending()) {
            newestFirst = newestFirst.reversed();
        }
        distinctCombined.sort(newestFirst);

        int fromIndex = (int) Math.min(pageable.getOffset(), distinctCombined.size());
        int toIndex = Math.min(fromIndex + pageable.getPageSize(), distinctCombined.size());
        long totalElements = posts.getTotalElements() + topicOpinions.getTotalElements() + pulseItems.getTotalElements();
        return new PageImpl<>(distinctCombined.subList(fromIndex, toIndex), pageable, totalElements);
    }

    @Override
    @Transactional(readOnly = true)
    public PostResponse getPostById(String email, Long id) {
        User user = email != null ? userRepository.findByEmail(email).orElse(null) : null;
        Profile profile = user != null ? profileRepository.findByUser(user).orElse(null) : null;
        String userLang = profile != null && profile.getPreferredLanguage() != null ? profile.getPreferredLanguage() : "EN";

        Post post = postRepository.findByIdAndStatus(id, PostStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found with id: " + id));

        return mapPostToResponse(post, user, userLang);
    }

    @Override
    public PostResponse updatePost(String email, Long id, UpdatePostRequest request) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Post post = postRepository.findByIdAndStatus(id, PostStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found with id: " + id));

        if (!post.getUser().getId().equals(user.getId())) {
            throw new IllegalArgumentException("User not authorized to update this post");
        }

        // Moderate OUTSIDE database transaction
        if (request.getContent() != null && !request.getContent().isBlank()) {
            aiService.moderateContent(user, request.getContent(), "POST");
        }

        return transactionTemplate.execute(status -> applyPostUpdate(user, post, request));
    }

    @Transactional
    public PostResponse applyPostUpdate(User user, Post post, UpdatePostRequest request) {
        if (request.getContent() != null && !request.getContent().isBlank()) {
            post.setOriginalContent(request.getContent());
        }

        if (request.getTitle() != null) post.setTitle(request.getTitle());
        if (request.getSummary() != null) post.setSummary(request.getSummary());
        if (request.getCaption() != null) post.setCaption(request.getCaption());
        if (request.getDescription() != null) post.setDescription(request.getDescription());
        if (request.getTopic() != null) post.setTopic(request.getTopic());
        if (request.getType() != null) post.setType(request.getType());
        if (request.getImageUrl() != null) post.setImageUrl(request.getImageUrl());

        Post updated = postRepository.save(post);

        Profile profile = profileRepository.findByUser(user).orElse(null);
        String userLang = profile != null && profile.getPreferredLanguage() != null ? profile.getPreferredLanguage() : "EN";

        return mapPostToResponse(updated, user, userLang);
    }

    @Override
    @Transactional
    public void deletePost(String email, Long id) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Post post = postRepository.findByIdAndStatus(id, PostStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found with id: " + id));

        if (!post.getUser().getId().equals(user.getId())) {
            throw new IllegalArgumentException("User not authorized to delete this post");
        }

        post.setStatus(PostStatus.DELETED);
        postRepository.save(post);
        if (post.getPulseItem() != null) {
            pulseItemRepository.decrementTakeCount(post.getPulseItem().getId());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PostResponse> getPostsByPulseItemId(String email, Long pulseItemId, Pageable pageable) {
        User user = email != null ? userRepository.findByEmail(email).orElse(null) : null;
        Profile profile = user != null ? profileRepository.findByUser(user).orElse(null) : null;
        String userLang = profile != null && profile.getPreferredLanguage() != null ? profile.getPreferredLanguage() : "EN";

        pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                pulseItemId, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found with id: " + pulseItemId));

        Page<Post> posts = postRepository.findByPulseItemIdAndStatus(pulseItemId, PostStatus.ACTIVE, pageable);
        return mapPostPageInBatch(posts, user, userLang);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PostResponse> getMyPosts(String email, Pageable pageable) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));
        Profile profile = profileRepository.findByUser(user).orElse(null);
        String userLang = profile != null && profile.getPreferredLanguage() != null ? profile.getPreferredLanguage() : "EN";

        Page<Post> posts = postRepository.findByUserIdAndStatus(user.getId(), PostStatus.ACTIVE, pageable);
        return mapPostPageInBatch(posts, user, userLang);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PostResponse> getLikedPosts(String email, Pageable pageable) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));
        Profile profile = profileRepository.findByUser(user).orElse(null);
        String userLang = profile != null && profile.getPreferredLanguage() != null ? profile.getPreferredLanguage() : "EN";

        Page<Post> likedPosts = postLikeRepository.findLikedPostsByUserId(user.getId(), pageable);
        return mapPostPageInBatch(likedPosts, user, userLang);
    }

    private Page<PostResponse> mapPostPageInBatch(Page<Post> posts, User user, String userLang) {
        if (posts == null || posts.isEmpty()) {
            return posts != null ? posts.map(p -> null) : Page.empty();
        }

        List<Long> postIds = posts.getContent().stream().map(Post::getId).toList();
        List<Long> authorUserIds = posts.getContent().stream()
                .filter(p -> p.getUser() != null && p.getUser().getId() != null)
                .map(p -> p.getUser().getId())
                .distinct()
                .toList();

        Map<Long, Profile> profileByUserIdMap = authorUserIds.isEmpty()
                ? Collections.emptyMap()
                : profileRepository.findByUserIdIn(authorUserIds).stream()
                .filter(p -> p.getUser() != null && p.getUser().getId() != null)
                .collect(Collectors.toMap(p -> p.getUser().getId(), p -> p, (p1, p2) -> p1));

        List<PostReactionRepository.PostReactionCountProjection> reactionCountProjections =
                postReactionRepository.findReactionCountsByPostIdIn(postIds);
        Map<Long, Map<ReactionType, Long>> reactionCountsByPostIdMap = new HashMap<>();
        for (PostReactionRepository.PostReactionCountProjection proj : reactionCountProjections) {
            if (proj.getPostId() != null && proj.getReactionType() != null && proj.getCount() != null && proj.getCount() > 0) {
                reactionCountsByPostIdMap
                        .computeIfAbsent(proj.getPostId(), k -> new EnumMap<>(ReactionType.class))
                        .put(proj.getReactionType(), proj.getCount());
            }
        }

        Map<Long, ReactionType> userReactionByPostIdMap = Collections.emptyMap();
        Set<Long> likedPostIdsSet = Collections.emptySet();
        Set<Long> savedPostIdsSet = Collections.emptySet();

        if (user != null) {
            List<com.mka.entity.PostReaction> userReactions = postReactionRepository.findByUserIdAndPostIdIn(user.getId(), postIds);
            userReactionByPostIdMap = userReactions.stream()
                    .filter(r -> r.getPost() != null && r.getPost().getId() != null && r.getReactionType() != null)
                    .collect(Collectors.toMap(r -> r.getPost().getId(), com.mka.entity.PostReaction::getReactionType, (r1, r2) -> r1));

            List<Long> likedPostIds = postLikeRepository.findLikedPostIdsByUserIdAndPostIdIn(user.getId(), postIds);
            likedPostIdsSet = new HashSet<>(likedPostIds);

            List<Long> savedPostIds = savedPostRepository.findSavedPostIdsByUserIdAndPostIdIn(user.getId(), postIds);
            savedPostIdsSet = new HashSet<>(savedPostIds);
        }

        final Map<Long, Profile> finalProfiles = profileByUserIdMap;
        final Map<Long, Map<ReactionType, Long>> finalReactionCounts = reactionCountsByPostIdMap;
        final Map<Long, ReactionType> finalUserReactions = userReactionByPostIdMap;
        final Set<Long> finalLikedPosts = likedPostIdsSet;
        final Set<Long> finalSavedPosts = savedPostIdsSet;

        return posts.map(p -> mapPostToResponseBatch(
                p,
                user,
                userLang,
                finalProfiles.get(p.getUser() != null ? p.getUser().getId() : null),
                finalReactionCounts.getOrDefault(p.getId(), Collections.emptyMap()),
                finalUserReactions.get(p.getId()),
                finalLikedPosts.contains(p.getId()),
                finalSavedPosts.contains(p.getId())
        ));
    }

    private String resolveAudioUrl(Post post) {
        if (post == null) return null;
        if (post.getAudioUrl() != null && !post.getAudioUrl().trim().isBlank()) {
            return com.mka.util.MediaUrlUtils.toAbsoluteUrl(post.getAudioUrl());
        }
        if (post.getMusicTrackId() != null) {
            return musicTrackRepository.findById(post.getMusicTrackId())
                    .map(t -> com.mka.util.MediaUrlUtils.toAbsoluteUrl("/media/music/audio/" + t.getAudioStorageKey()))
                    .orElse(null);
        }
        return null;
    }

    private PostResponse mapPostToResponse(Post post, User currentUser, String targetLanguage) {
        String translated = post.getOriginalContent();
        String translatedTitle = post.getTitle();

        if (targetLanguage != null && !targetLanguage.equalsIgnoreCase(post.getOriginalLanguage())) {
            try {
                if (translationService != null && post.getOriginalContent() != null && !post.getOriginalContent().isBlank()) {
                    TranslationResponse response = translationService.translateForDisplay(
                            post.getOriginalContent(),
                            post.getOriginalLanguage(),
                            targetLanguage
                    );
                    if (response != null && response.getTranslatedText() != null) {
                        translated = response.getTranslatedText();
                    }
                }
            } catch (Throwable ex) {
                log.warn("Post content translation skipped/failed [Post ID: {}]: {}", post.getId(), ex.getMessage());
            }

            if (post.getTitle() != null && !post.getTitle().isBlank()) {
                try {
                    if (translationService != null) {
                        TranslationResponse titleResp = translationService.translateForDisplay(
                                post.getTitle(),
                                post.getOriginalLanguage(),
                                targetLanguage
                        );
                        if (titleResp != null && titleResp.getTranslatedText() != null) {
                            translatedTitle = titleResp.getTranslatedText();
                        }
                    }
                } catch (Throwable ex) {
                    log.warn("Post title translation skipped/failed [Post ID: {}]: {}", post.getId(), ex.getMessage());
                }
            }
        }

        Map<ReactionType, Long> reactionCounts = new EnumMap<>(ReactionType.class);
        for (ReactionType type : ReactionType.values()) {
            long count = postReactionRepository.countByPostIdAndReactionType(post.getId(), type);
            if (count > 0) {
                reactionCounts.put(type, count);
            }
        }

        ReactionType userReaction = currentUser != null
                ? postReactionRepository.findByPostIdAndUserId(post.getId(), currentUser.getId())
                .map(com.mka.entity.PostReaction::getReactionType).orElse(null)
                : null;

        boolean isLiked = currentUser != null && postLikeRepository.existsByPostIdAndUserId(post.getId(), currentUser.getId());
        boolean isSaved = currentUser != null && savedPostRepository.existsByUserIdAndPostId(currentUser.getId(), post.getId());

        Profile authorProfile = post.getUser() != null ? profileRepository.findByUser(post.getUser()).orElse(null) : null;
        String handle = resolveSafeDisplayUsername(authorProfile, post.getUsername(), post.getUser());
        boolean isOwner = currentUser != null && post.getUser() != null && currentUser.getId().equals(post.getUser().getId());

        return PostResponse.builder()
                .id(post.getId())
                .postId(post.getFormattedPostId())
                .feedItemId("POST_" + post.getId())
                .feedItemType("POST")
                .sourceId(post.getId())
                .pulseItemId(post.getPulseItem() != null ? post.getPulseItem().getId() : null)
                .authorId(isOwner && post.getUser() != null ? post.getUser().getId() : null)
                .isOwnPost(isOwner)
                .username(handle)
                .title(post.getTitle())
                .translatedTitle(translatedTitle)
                .summary(post.getSummary())
                .caption(post.getCaption())
                .description(post.getDescription())
                .authorAvatar(post.getAuthorAvatar())
                .originalContent(post.getOriginalContent())
                .translatedContent(translated)
                .originalLanguage(post.getOriginalLanguage())
                .displayLanguage(targetLanguage != null ? targetLanguage : post.getOriginalLanguage())
                .topic(post.getTopic())
                .type(post.getType())
                .status(post.getStatus())
                .imageUrl(com.mka.util.MediaUrlUtils.toCanonicalRelativeUrl(post.getImageUrl()))
                .audioUrl(resolveAudioUrl(post))
                .movieName(post.getMovieName())
                .movieRating(post.getMovieRating())
                .isSpoiler(post.getIsSpoiler())
                .mood(post.getMood())
                .likeCount(post.getLikeCount() != null ? post.getLikeCount() : 0L)
                .commentCount(post.getCommentCount() != null ? post.getCommentCount() : 0L)
                .reactionCounts(reactionCounts)
                .userReaction(userReaction)
                .isLikedByCurrentUser(isLiked)
                .isSavedByCurrentUser(isSaved)
                .isMusicCommunity(post.getIsMusicCommunity())
                .musicTrackId(post.getMusicTrackId())
                .createdAt(post.getCreatedAt())
                .build();
    }

    private PostResponse mapPostToResponseBatch(
            Post post,
            User currentUser,
            String targetLanguage,
            Profile authorProfile,
            Map<ReactionType, Long> reactionCounts,
            ReactionType userReaction,
            boolean isLiked,
            boolean isSaved
    ) {
        String translated = post.getOriginalContent();
        String translatedTitle = post.getTitle();

        if (targetLanguage != null && !targetLanguage.equalsIgnoreCase(post.getOriginalLanguage())) {
            try {
                if (translationService != null && post.getOriginalContent() != null && !post.getOriginalContent().isBlank()) {
                    TranslationResponse response = translationService.translateForDisplay(
                            post.getOriginalContent(),
                            post.getOriginalLanguage(),
                            targetLanguage
                    );
                    if (response != null && response.getTranslatedText() != null) {
                        translated = response.getTranslatedText();
                    }
                }
            } catch (Throwable ex) {
                log.warn("Post content translation skipped/failed [Post ID: {}]: {}", post.getId(), ex.getMessage());
            }

            if (post.getTitle() != null && !post.getTitle().isBlank()) {
                try {
                    if (translationService != null) {
                        TranslationResponse titleResp = translationService.translateForDisplay(
                                post.getTitle(),
                                post.getOriginalLanguage(),
                                targetLanguage
                        );
                        if (titleResp != null && titleResp.getTranslatedText() != null) {
                            translatedTitle = titleResp.getTranslatedText();
                        }
                    }
                } catch (Throwable ex) {
                    log.warn("Post title translation skipped/failed [Post ID: {}]: {}", post.getId(), ex.getMessage());
                }
            }
        }

        String handle = resolveSafeDisplayUsername(authorProfile, post.getUsername(), post.getUser());
        boolean isOwner = currentUser != null && post.getUser() != null && currentUser.getId().equals(post.getUser().getId());

        return PostResponse.builder()
                .id(post.getId())
                .postId(post.getFormattedPostId())
                .feedItemId("POST_" + post.getId())
                .feedItemType("POST")
                .sourceId(post.getId())
                .pulseItemId(post.getPulseItem() != null ? post.getPulseItem().getId() : null)
                .authorId(isOwner && post.getUser() != null ? post.getUser().getId() : null)
                .isOwnPost(isOwner)
                .username(handle)
                .title(post.getTitle())
                .translatedTitle(translatedTitle)
                .summary(post.getSummary())
                .caption(post.getCaption())
                .description(post.getDescription())
                .authorAvatar(post.getAuthorAvatar())
                .originalContent(post.getOriginalContent())
                .translatedContent(translated)
                .originalLanguage(post.getOriginalLanguage())
                .displayLanguage(targetLanguage != null ? targetLanguage : post.getOriginalLanguage())
                .topic(post.getTopic())
                .type(post.getType())
                .status(post.getStatus())
                .imageUrl(com.mka.util.MediaUrlUtils.toCanonicalRelativeUrl(post.getImageUrl()))
                .audioUrl(resolveAudioUrl(post))
                .movieName(post.getMovieName())
                .movieRating(post.getMovieRating())
                .isSpoiler(post.getIsSpoiler())
                .mood(post.getMood())
                .likeCount(post.getLikeCount() != null ? post.getLikeCount() : 0L)
                .commentCount(post.getCommentCount() != null ? post.getCommentCount() : 0L)
                .reactionCounts(reactionCounts)
                .userReaction(userReaction)
                .isLikedByCurrentUser(isLiked)
                .isSavedByCurrentUser(isSaved)
                .isMusicCommunity(post.getIsMusicCommunity())
                .musicTrackId(post.getMusicTrackId())
                .createdAt(post.getCreatedAt())
                .build();
    }

    private List<PostResponse> mapTopicOpinionsToFeed(List<Comment> comments, User currentUser, String targetLanguage) {
        if (comments.isEmpty()) {
            return List.of();
        }

        List<Long> commentIds = comments.stream().map(Comment::getId).toList();
        List<Long> authorIds = comments.stream()
                .filter(c -> c.getUser() != null && c.getUser().getId() != null)
                .map(c -> c.getUser().getId())
                .distinct()
                .toList();
        Map<Long, Profile> profiles = authorIds.isEmpty() ? Collections.emptyMap()
                : profileRepository.findByUserIdIn(authorIds).stream()
                .filter(p -> p.getUser() != null && p.getUser().getId() != null)
                .collect(Collectors.toMap(p -> p.getUser().getId(), p -> p, (left, right) -> left));

        Map<Long, Map<ReactionType, Long>> reactionCounts = new HashMap<>();
        for (CommentReactionRepository.CommentReactionCountProjection count
                : commentReactionRepository.findReactionCountsByCommentIdIn(commentIds)) {
            reactionCounts.computeIfAbsent(count.getCommentId(), ignored -> new EnumMap<>(ReactionType.class))
                    .put(count.getReactionType(), count.getCount());
        }

        Map<Long, ReactionType> userReactions = currentUser == null ? Collections.emptyMap()
                : commentReactionRepository.findByUserIdAndCommentIdIn(currentUser.getId(), commentIds).stream()
                .collect(Collectors.toMap(
                        reaction -> reaction.getComment().getId(),
                        com.mka.entity.CommentReaction::getReactionType,
                        (left, right) -> left));
        Set<Long> likedCommentIds = currentUser == null ? Collections.emptySet()
                : new HashSet<>(commentLikeRepository.findLikedCommentIdsByUserIdAndCommentIdIn(
                        currentUser.getId(), commentIds));

        Map<Long, Long> replyCounts = commentRepository
                .findByParentCommentIdInAndStatus(commentIds, CommentStatus.ACTIVE).stream()
                .collect(Collectors.groupingBy(
                        reply -> reply.getParentComment().getId(),
                        Collectors.counting()));

        return comments.stream().map(comment -> {
            String translated = comment.getOriginalContent();
            if (targetLanguage != null
                    && !targetLanguage.equalsIgnoreCase(comment.getOriginalLanguage())
                    && comment.getOriginalContent() != null
                    && !comment.getOriginalContent().isBlank()) {
                try {
                    TranslationResponse response = translationService.translateForDisplay(
                            comment.getOriginalContent(), comment.getOriginalLanguage(), targetLanguage);
                    if (response != null && response.getTranslatedText() != null) {
                        translated = response.getTranslatedText();
                    }
                } catch (Throwable ex) {
                    log.warn("Topic opinion translation skipped/failed [Comment ID: {}]: {}",
                            comment.getId(), ex.getMessage());
                }
            }

            Profile authorProfile = comment.getUser() == null ? null : profiles.get(comment.getUser().getId());
            String handle = resolveSafeDisplayUsername(authorProfile, null, comment.getUser());
            String topicName = comment.getCustomTopic().getName();
            boolean isOwner = currentUser != null && comment.getUser() != null && currentUser.getId().equals(comment.getUser().getId());

            return PostResponse.builder()
                    .postId("TOPIC_OPINION_" + comment.getId())
                    .feedItemId("TOPIC_OPINION_" + comment.getId())
                    .feedItemType("TOPIC_OPINION")
                    .sourceId(comment.getId())
                    .topicId(comment.getCustomTopic().getId())
                    .authorId(isOwner && comment.getUser() != null ? comment.getUser().getId() : null)
                    .isOwnPost(isOwner)
                    .username(handle)
                    .authorAvatar(comment.getAuthorAvatar())
                    .originalContent(comment.getOriginalContent())
                    .translatedContent(translated)
                    .originalLanguage(comment.getOriginalLanguage())
                    .displayLanguage(targetLanguage != null ? targetLanguage : comment.getOriginalLanguage())
                    .topic(topicName)
                    .subtopic(topicName)
                    .type(comment.getImageUrl() == null || comment.getImageUrl().isBlank()
                            ? PostType.TEXT : PostType.IMAGE)
                    .status(PostStatus.ACTIVE)
                    .imageUrl(com.mka.util.MediaUrlUtils.toCanonicalRelativeUrl(comment.getImageUrl()))
                    .likeCount(comment.getLikeCount() != null ? comment.getLikeCount() : 0L)
                    .commentCount(replyCounts.getOrDefault(comment.getId(), 0L))
                    .reactionCounts(reactionCounts.getOrDefault(comment.getId(), Collections.emptyMap()))
                    .userReaction(userReactions.get(comment.getId()))
                    .isLikedByCurrentUser(likedCommentIds.contains(comment.getId()))
                    .isSavedByCurrentUser(false)
                    .createdAt(comment.getCreatedAt())
                    .build();
        }).toList();
    }

    private List<PostResponse> mapPulseItemsToFeed(List<PulseItem> pulseItems, User currentUser, String targetLanguage) {
        if (pulseItems.isEmpty()) {
            return List.of();
        }

        List<Long> pulseItemIds = pulseItems.stream().map(PulseItem::getId).toList();

        Map<Long, Map<ReactionType, Long>> reactionCounts = new HashMap<>();
        for (PulseReactionRepository.PulseReactionCountProjection proj
                : pulseReactionRepository.findReactionCountsByPulseItemIdIn(pulseItemIds)) {
            reactionCounts.computeIfAbsent(proj.getPulseItemId(), ignored -> new EnumMap<>(ReactionType.class))
                    .put(proj.getReactionType(), proj.getCount());
        }

        Map<Long, ReactionType> userReactions = currentUser == null ? Collections.emptyMap()
                : pulseReactionRepository.findByUserIdAndPulseItemIdIn(currentUser.getId(), pulseItemIds).stream()
                .collect(Collectors.toMap(
                        reaction -> reaction.getPulseItem().getId(),
                        com.mka.entity.PulseReaction::getReactionType,
                        (left, right) -> left));

        return pulseItems.stream().map(item -> {
            String translatedContent = item.getContent() != null ? item.getContent() : (item.getSummary() != null ? item.getSummary() : item.getTitle());
            String translatedTitle = item.getTitle();

            if (targetLanguage != null && !"EN".equalsIgnoreCase(targetLanguage) && translationService != null) {
                if (translatedContent != null && !translatedContent.isBlank()) {
                    try {
                        TranslationResponse response = translationService.translateForDisplay(
                                translatedContent, "EN", targetLanguage);
                        if (response != null && response.getTranslatedText() != null) {
                            translatedContent = response.getTranslatedText();
                        }
                    } catch (Throwable ex) {
                        log.warn("Pulse content translation skipped/failed [Pulse ID: {}]: {}", item.getId(), ex.getMessage());
                    }
                }
                if (translatedTitle != null && !translatedTitle.isBlank()) {
                    try {
                        TranslationResponse titleResp = translationService.translateForDisplay(
                                translatedTitle, "EN", targetLanguage);
                        if (titleResp != null && titleResp.getTranslatedText() != null) {
                            translatedTitle = titleResp.getTranslatedText();
                        }
                    } catch (Throwable ex) {
                        log.warn("Pulse title translation skipped/failed [Pulse ID: {}]: {}", item.getId(), ex.getMessage());
                    }
                }
            }

            String sourceName = item.getSourceName() != null && !item.getSourceName().isBlank()
                    ? item.getSourceName() : "Awaaj Pulse";

            return PostResponse.builder()
                    .id(item.getId())
                    .postId("PULSE_" + item.getId())
                    .feedItemId("PULSE_" + item.getId())
                    .feedItemType("PULSE_DISCUSSION")
                    .sourceId(item.getId())
                    .pulseItemId(item.getId())
                    .authorId(null)
                    .username(sourceName)
                    .title(item.getTitle())
                    .translatedTitle(translatedTitle)
                    .summary(item.getSummary())
                    .authorAvatar(null)
                    .originalContent(item.getContent() != null ? item.getContent() : (item.getSummary() != null ? item.getSummary() : item.getTitle()))
                    .translatedContent(translatedContent)
                    .originalLanguage("EN")
                    .displayLanguage(targetLanguage != null ? targetLanguage : "EN")
                    .topic(item.getTopic())
                    .subtopic(item.getSubtopic())
                    .type(item.getImageUrl() != null && !item.getImageUrl().isBlank() ? PostType.IMAGE : PostType.TEXT)
                    .status(PostStatus.ACTIVE)
                    .imageUrl(com.mka.util.MediaUrlUtils.toAbsoluteUrl(item.getImageUrl()))
                    .likeCount(item.getLikeCount() != null ? item.getLikeCount() : 0L)
                    .commentCount(item.getCommentCount() != null ? item.getCommentCount() : 0L)
                    .reactionCounts(reactionCounts.getOrDefault(item.getId(), Collections.emptyMap()))
                    .userReaction(userReactions.get(item.getId()))
                    .isLikedByCurrentUser(userReactions.containsKey(item.getId()))
                    .isSavedByCurrentUser(false)
                    .createdAt(item.getPublishedAt() != null ? item.getPublishedAt() : item.getCreatedAt())
                    .build();
        }).toList();
    }

    private String detectTextLanguage(String text, String requestedLang, String fallbackLang) {
        if (requestedLang != null && !requestedLang.isBlank() && !"auto".equalsIgnoreCase(requestedLang.trim())) {
            return requestedLang.trim();
        }
        if (text == null || text.isBlank()) {
            return fallbackLang != null ? fallbackLang : "EN";
        }
        if (text.matches(".*[\\u0900-\\u097F].*")) {
            return (fallbackLang != null && ("MR".equalsIgnoreCase(fallbackLang) || "Marathi".equalsIgnoreCase(fallbackLang))) ? "MR" : "HI";
        }
        if (text.matches(".*[\\u0980-\\u09FF].*")) return "BN";
        if (text.matches(".*[\\u0A00-\\u0A7F].*")) return "PA";
        if (text.matches(".*[\\u0A80-\\u0AFF].*")) return "GU";
        if (text.matches(".*[\\u0B00-\\u0B7F].*")) return "OR";
        if (text.matches(".*[\\u0B80-\\u0BFF].*")) return "TA";
        if (text.matches(".*[\\u0C00-\\u0C7F].*")) return "TE";
        if (text.matches(".*[\\u0C80-\\u0CFF].*")) return "KN";
        if (text.matches(".*[\\u0D00-\\u0D7F].*")) return "ML";
        if (text.matches(".*[\\u0600-\\u06FF].*")) return "UR";

        return fallbackLang != null ? fallbackLang : "EN";
    }

    private void validatePostContent(CreatePostRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Post request cannot be null.");
        }
        boolean hasText = (request.getContent() != null && !request.getContent().trim().isBlank())
                || (request.getTitle() != null && !request.getTitle().trim().isBlank())
                || (request.getDescription() != null && !request.getDescription().trim().isBlank())
                || (request.getSummary() != null && !request.getSummary().trim().isBlank())
                || (request.getCaption() != null && !request.getCaption().trim().isBlank());

        boolean hasImage = request.getImageUrl() != null && !request.getImageUrl().trim().isBlank();
        boolean hasAudio = request.getAudioUrl() != null && !request.getAudioUrl().trim().isBlank();
        boolean hasMusicTrack = request.getMusicTrackId() != null;

        if (!hasText && !hasImage && !hasAudio && !hasMusicTrack) {
            throw new IllegalArgumentException("Post must contain text content or a supported attachment (image or audio).");
        }

        if (hasImage) {
            String canonicalMediaUrl = com.mka.util.MediaUrlUtils.validateAndCanonicalizeMediaUrl(request.getImageUrl());
            request.setImageUrl(canonicalMediaUrl);
        }
    }

    private String resolveSafeDisplayUsername(Profile profile, String storedUsername, User user) {
        if (profile != null && profile.getUsername() != null && !profile.getUsername().isBlank()) {
            String u = profile.getUsername().trim();
            if (!u.contains("@") || !u.contains(".")) {
                return u.startsWith("@") ? u : "@" + u;
            }
        }
        if (storedUsername != null && !storedUsername.isBlank()) {
            String u = storedUsername.trim();
            if (!u.contains("@") && !u.contains(" ") && !u.equalsIgnoreCase("anonymous") && !u.startsWith("user_")) {
                return u.startsWith("@") ? u : "@" + u;
            }
        }
        if (user != null && user.getId() != null) {
            return "user_" + user.getId();
        }
        return "Anonymous";
    }
}
