package com.mka.service.impl;

import com.mka.dto.request.CreateCommentRequest;
import com.mka.dto.response.CommentResponse;
import com.mka.entity.Comment;
import com.mka.entity.CustomTopic;
import com.mka.entity.Post;
import com.mka.entity.Profile;
import com.mka.entity.PulseItem;
import com.mka.entity.User;
import com.mka.enums.CommentStatus;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.NotificationType;
import com.mka.enums.PostStatus;
import com.mka.enums.ReactionType;
import com.mka.exception.ResourceNotFoundException;
import com.mka.repository.CommentLikeRepository;
import com.mka.repository.CommentReactionRepository;
import com.mka.repository.CommentRepository;
import com.mka.repository.CustomTopicRepository;
import com.mka.repository.PostRepository;
import com.mka.repository.ProfileRepository;
import com.mka.repository.PulseItemRepository;
import com.mka.repository.UserRepository;
import com.mka.service.AiService;
import com.mka.service.CommentService;
import com.mka.service.NotificationService;
import com.mka.translation.dto.TranslationResponse;
import com.mka.translation.service.TranslationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CommentServiceImpl implements CommentService {

    private final CommentRepository commentRepository;
    private final CustomTopicRepository customTopicRepository;
    private final PostRepository postRepository;
    private final PulseItemRepository pulseItemRepository;
    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final CommentLikeRepository commentLikeRepository;
    private final CommentReactionRepository commentReactionRepository;
    private final AiService aiService;
    private final NotificationService notificationService;
    private final TranslationService translationService;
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
    public CommentResponse createComment(String email, Long postId, CreateCommentRequest request) {
        validateNewComment(request);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Post post = postRepository.findByIdAndStatus(postId, PostStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found with id: " + postId));

        // Moderate OUTSIDE database transaction
        moderateTextIfPresent(user, request);

        return transactionTemplate.execute(status -> persistComment(user, post, postId, request));
    }

    @Transactional
    public CommentResponse persistComment(User user, Post post, Long postId, CreateCommentRequest request) {
        Profile userProfile = profileRepository.findByUser(user).orElse(null);
        String avatar = userProfile != null && userProfile.getAvatar() != null
                ? userProfile.getAvatar() : "avatar_default";
        String safeHandle = resolveSafeDisplayUsername(userProfile, null, user);
        String senderHandle = safeHandle.startsWith("@") ? safeHandle : "@" + safeHandle;

        Comment comment = Comment.builder()
                .post(post)
                .user(user)
                .authorAvatar(avatar)
                .originalContent(request.getContent() != null ? request.getContent() : "")
                .imageUrl(request.getImageUrl() != null && !request.getImageUrl().trim().isBlank() ? request.getImageUrl().trim() : null)
                .originalLanguage(request.getOriginalLanguage() != null ? request.getOriginalLanguage() : "EN")
                .status(CommentStatus.ACTIVE)
                .likeCount(0L)
                .build();

        Comment savedComment = commentRepository.save(comment);

        postRepository.incrementCommentCount(postId);

        if (!post.getUser().getId().equals(user.getId())) {
            notificationService.createNotification(
                    post.getUser(),
                    user,
                    avatar,
                    NotificationType.COMMENT,
                    senderHandle + " commented on your post",
                    post.getId()
            );
        }

        return mapToResponse(savedComment, user);
    }

    @Override
    public CommentResponse createTopicComment(String email, Long topicId, CreateCommentRequest request) {
        validateNewComment(request);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));
        CustomTopic topic = customTopicRepository.findById(topicId)
                .orElseThrow(() -> new ResourceNotFoundException("Topic not found with id: " + topicId));

        // Moderate OUTSIDE database transaction
        moderateTextIfPresent(user, request);

        return transactionTemplate.execute(status -> persistTopicComment(user, topic, request));
    }

    @Transactional
    public CommentResponse persistTopicComment(User user, CustomTopic topic, CreateCommentRequest request) {
        Profile profile = profileRepository.findByUser(user).orElse(null);
        String avatar = profile != null && profile.getAvatar() != null ? profile.getAvatar() : "avatar_default";

        Comment comment = Comment.builder()
                .customTopic(topic)
                .user(user)
                .authorAvatar(avatar)
                .originalContent(request.getContent())
                .imageUrl(request.getImageUrl())
                .originalLanguage(request.getOriginalLanguage() != null ? request.getOriginalLanguage() : "EN")
                .status(CommentStatus.ACTIVE)
                .likeCount(0L)
                .build();
        return mapToResponse(commentRepository.save(comment), user);
    }

    @Override
    public CommentResponse createPulseComment(String email, Long pulseItemId, CreateCommentRequest request) {
        validateNewComment(request);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        PulseItem pulseItem = pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                pulseItemId, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found or not available for discussion: " + pulseItemId));

        if (pulseItem.getPublishedAt() != null && pulseItem.getPublishedAt().isAfter(java.time.Instant.now())) {
            throw new ResourceNotFoundException("Pulse item not found or not available for discussion: " + pulseItemId);
        }

        // Moderate OUTSIDE database transaction
        moderateTextIfPresent(user, request);

        return transactionTemplate.execute(status -> persistPulseComment(user, pulseItem, pulseItemId, request));
    }

    @Transactional
    public CommentResponse persistPulseComment(User user, PulseItem pulseItem, Long pulseItemId, CreateCommentRequest request) {
        Profile userProfile = profileRepository.findByUser(user).orElse(null);
        String avatar = userProfile != null && userProfile.getAvatar() != null
                ? userProfile.getAvatar() : "avatar_default";

        Comment comment = Comment.builder()
                .pulseItem(pulseItem)
                .user(user)
                .authorAvatar(avatar)
                .originalContent(request.getContent())
                .imageUrl(request.getImageUrl())
                .originalLanguage(request.getOriginalLanguage() != null ? request.getOriginalLanguage() : "EN")
                .status(CommentStatus.ACTIVE)
                .likeCount(0L)
                .build();

        Comment savedComment = commentRepository.save(comment);

        pulseItemRepository.incrementCommentCount(pulseItemId);

        return mapToResponse(savedComment, user);
    }

    @Override
    public CommentResponse replyToComment(String email, Long commentId, CreateCommentRequest request) {
        validateNewComment(request);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Comment parentComment = commentRepository.findByIdAndStatus(commentId, CommentStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Comment not found with id: " + commentId));

        if (parentComment.getPulseItem() != null) {
            Long pulseItemId = parentComment.getPulseItem().getId();
            PulseItem parentPulse = null;
            if (org.hibernate.Hibernate.isInitialized(parentComment.getPulseItem())) {
                parentPulse = parentComment.getPulseItem();
            } else if (pulseItemId != null) {
                parentPulse = pulseItemRepository.findById(pulseItemId).orElse(null);
            }
            if (parentPulse == null
                    || parentPulse.getPublicationStatus() != PublicationStatus.PUBLISHED
                    || parentPulse.getModerationStatus() != ModerationStatus.VISIBLE
                    || (parentPulse.getPublishedAt() != null && parentPulse.getPublishedAt().isAfter(Instant.now()))) {
                throw new IllegalArgumentException("Cannot reply to a comment on an unpublished or hidden Pulse item");
            }
        }

        // Moderate OUTSIDE database transaction
        moderateTextIfPresent(user, request);

        return transactionTemplate.execute(status -> persistReplyComment(user, parentComment, request));
    }

    @Transactional
    public CommentResponse persistReplyComment(User user, Comment parentComment, CreateCommentRequest request) {
        Profile userProfile = profileRepository.findByUser(user).orElse(null);
        String avatar = userProfile != null && userProfile.getAvatar() != null
                ? userProfile.getAvatar() : "avatar_default";
        String safeHandle = resolveSafeDisplayUsername(userProfile, null, user);
        String senderHandle = safeHandle.startsWith("@") ? safeHandle : "@" + safeHandle;

        Comment managedParent = (parentComment != null && parentComment.getId() != null)
                ? commentRepository.findByIdAndStatus(parentComment.getId(), CommentStatus.ACTIVE).orElse(parentComment)
                : parentComment;

        // Normalize replies to the existing supported one-level nesting model
        Comment rootParent = managedParent.getParentComment() != null ? managedParent.getParentComment() : managedParent;

        Comment reply = Comment.builder()
                .post(rootParent.getPost())
                .customTopic(rootParent.getCustomTopic())
                .pulseItem(rootParent.getPulseItem())
                .parentComment(rootParent)
                .user(user)
                .authorAvatar(avatar)
                .originalContent(request.getContent())
                .imageUrl(request.getImageUrl())
                .originalLanguage(request.getOriginalLanguage() != null ? request.getOriginalLanguage() : "EN")
                .status(CommentStatus.ACTIVE)
                .likeCount(0L)
                .build();

        Comment savedReply = commentRepository.save(reply);

        Post post = rootParent.getPost();
        if (post != null) {
            postRepository.incrementCommentCount(post.getId());
        } else if (rootParent.getPulseItem() != null) {
            pulseItemRepository.incrementCommentCount(rootParent.getPulseItem().getId());
        }

        if (!managedParent.getUser().getId().equals(user.getId())) {
            Long targetId = post != null ? post.getId()
                    : (rootParent.getCustomTopic() != null ? rootParent.getCustomTopic().getId()
                    : (rootParent.getPulseItem() != null ? rootParent.getPulseItem().getId() : null));
            notificationService.createNotification(
                    managedParent.getUser(),
                    user,
                    avatar,
                    NotificationType.REPLY,
                    senderHandle + " replied to your comment",
                    targetId
            );
        }

        return mapToResponse(savedReply, user);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CommentResponse> getCommentsByPostId(String email, Long postId, Pageable pageable) {
        User user = email != null ? userRepository.findByEmail(email).orElse(null) : null;

        Page<Comment> rootComments = commentRepository.findByPostIdAndParentCommentIsNullAndStatus(
                postId, CommentStatus.ACTIVE, pageable);

        return mapCommentPageInBatch(user, rootComments);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CommentResponse> getCommentsByTopicId(String email, Long topicId, Pageable pageable) {
        customTopicRepository.findById(topicId)
                .orElseThrow(() -> new ResourceNotFoundException("Topic not found with id: " + topicId));
        User user = email != null ? userRepository.findByEmail(email).orElse(null) : null;
        Page<Comment> rootComments = commentRepository.findByCustomTopicIdAndParentCommentIsNullAndStatus(
                topicId, CommentStatus.ACTIVE, pageable);
        return mapCommentPageInBatch(user, rootComments);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CommentResponse> getCommentsByPulseItemId(String email, Long pulseItemId, Pageable pageable) {
        pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                pulseItemId, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found with id: " + pulseItemId));

        User user = email != null ? userRepository.findByEmail(email).orElse(null) : null;
        Page<Comment> rootComments = commentRepository.findByPulseItemIdAndParentCommentIsNullAndStatus(
                pulseItemId, CommentStatus.ACTIVE, pageable);
        return mapCommentPageInBatch(user, rootComments);
    }

    private Page<CommentResponse> mapCommentPageInBatch(User user, Page<Comment> rootComments) {
        if (rootComments.isEmpty()) {
            return rootComments.map(c -> null);
        }

        List<Long> rootCommentIds = rootComments.getContent().stream().map(Comment::getId).collect(Collectors.toList());
        List<Comment> allReplies = commentRepository.findByParentCommentIdInAndStatus(rootCommentIds, CommentStatus.ACTIVE);

        Map<Long, List<Comment>> repliesByParentId = allReplies.stream()
                .filter(r -> r.getParentComment() != null)
                .collect(Collectors.groupingBy(r -> r.getParentComment().getId()));

        List<Comment> allComments = new java.util.ArrayList<>(rootComments.getContent());
        allComments.addAll(allReplies);

        List<Long> allCommentIds = allComments.stream().map(Comment::getId).collect(Collectors.toList());

        java.util.Set<Long> authorUserIds = allComments.stream()
                .map(c -> c.getUser() != null ? c.getUser().getId() : null)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());

        List<Profile> authorProfiles = authorUserIds.isEmpty() ? List.of() :
                profileRepository.findByUserIdIn(new java.util.ArrayList<>(authorUserIds));

        Map<Long, Profile> authorProfilesByUserId = authorProfiles.stream()
                .filter(p -> p.getUser() != null)
                .collect(Collectors.toMap(p -> p.getUser().getId(), p -> p, (p1, p2) -> p1));

        String userLang = "EN";
        if (user != null) {
            Profile currentUserProfile = authorProfilesByUserId.get(user.getId());
            if (currentUserProfile == null) {
                currentUserProfile = profileRepository.findByUser(user).orElse(null);
            }
            if (currentUserProfile != null && currentUserProfile.getPreferredLanguage() != null) {
                userLang = currentUserProfile.getPreferredLanguage();
            }
        }

        Map<Long, Map<ReactionType, Long>> reactionCountsByCommentId = new java.util.HashMap<>();
        if (!allCommentIds.isEmpty()) {
            List<CommentReactionRepository.CommentReactionCountProjection> counts =
                    commentReactionRepository.findReactionCountsByCommentIdIn(allCommentIds);
            for (CommentReactionRepository.CommentReactionCountProjection projection : counts) {
                reactionCountsByCommentId
                        .computeIfAbsent(projection.getCommentId(), k -> new EnumMap<>(ReactionType.class))
                        .put(projection.getReactionType(), projection.getCount());
            }
        }

        java.util.Set<Long> userLikedCommentIds = (user != null && !allCommentIds.isEmpty())
                ? new java.util.HashSet<>(commentLikeRepository.findLikedCommentIdsByUserIdAndCommentIdIn(user.getId(), allCommentIds))
                : java.util.Set.of();

        final String finalUserLang = userLang;

        java.util.function.Function<Comment, CommentResponse> mapCommentInBatch = (c) -> {
            String translated = c.getOriginalContent();
            if (finalUserLang != null && !finalUserLang.equalsIgnoreCase(c.getOriginalLanguage())) {
                try {
                    TranslationResponse resp = translationService.translateForDisplay(
                            c.getOriginalContent(),
                            c.getOriginalLanguage(),
                            finalUserLang
                    );
                    if (resp != null && resp.getTranslatedText() != null) {
                        translated = resp.getTranslatedText();
                    }
                } catch (Exception ex) {
                    // Fallback gracefully
                }
            }

            Map<ReactionType, Long> reactionCounts = reactionCountsByCommentId.getOrDefault(c.getId(), Map.of());
            boolean isLiked = userLikedCommentIds.contains(c.getId());

            Profile authorProfile = c.getUser() != null ? authorProfilesByUserId.get(c.getUser().getId()) : null;
            String handle = resolveSafeDisplayUsername(authorProfile, null, c.getUser());

            return CommentResponse.builder()
                    .id(c.getId())
                    .postId(c.getPost() != null ? c.getPost().getId() : null)
                    .topicId(c.getCustomTopic() != null ? c.getCustomTopic().getId() : null)
                    .pulseItemId(c.getPulseItem() != null ? c.getPulseItem().getId() : null)
                    .parentCommentId(c.getParentComment() != null ? c.getParentComment().getId() : null)
                    .authorId(c.getUser() != null ? c.getUser().getId() : null)
                    .username(handle)
                    .authorUsername(handle)
                    .authorAvatar(c.getAuthorAvatar())
                    .originalContent(c.getOriginalContent())
                    .translatedContent(translated)
                    .imageUrl(com.mka.util.MediaUrlUtils.toAbsoluteUrl(c.getImageUrl()))
                    .originalLanguage(c.getOriginalLanguage())
                    .displayLanguage(finalUserLang != null ? finalUserLang : c.getOriginalLanguage())
                    .likeCount(c.getLikeCount() != null ? c.getLikeCount() : 0L)
                    .reactionCounts(reactionCounts)
                    .isLikedByCurrentUser(isLiked)
                    .createdAt(c.getCreatedAt())
                    .build();
        };

        return rootComments.map(root -> {
            CommentResponse resp = mapCommentInBatch.apply(root);
            List<Comment> childReplies = repliesByParentId.getOrDefault(root.getId(), List.of());
            resp.setReplies(childReplies.stream().map(mapCommentInBatch).collect(Collectors.toList()));
            return resp;
        });
    }

    @Override
    public CommentResponse updateComment(String email, Long id, CreateCommentRequest request) {
        if (request == null || request.getContent() == null || request.getContent().trim().isEmpty()) {
            throw new IllegalArgumentException("Comment content cannot be empty");
        }
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Comment comment = commentRepository.findByIdAndStatus(id, CommentStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Comment not found with id: " + id));

        if (!comment.getUser().getId().equals(user.getId())) {
            throw new IllegalArgumentException("User not authorized to update this comment");
        }

        // Moderate OUTSIDE database transaction
        moderateTextIfPresent(user, request);

        return transactionTemplate.execute(status -> persistUpdatedComment(user, comment, request.getContent()));
    }

    @Transactional
    public CommentResponse persistUpdatedComment(User user, Comment comment, String content) {
        comment.setOriginalContent(content);
        Comment updated = commentRepository.save(comment);
        return mapToResponse(updated, user);
    }

    @Override
    @Transactional
    public void deleteComment(String email, Long id) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Comment comment = commentRepository.findActiveForUpdate(id, CommentStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Comment not found with id: " + id));

        if (!comment.getUser().getId().equals(user.getId())) {
            throw new IllegalArgumentException("User not authorized to delete this comment");
        }

        comment.setStatus(CommentStatus.DELETED);
        commentRepository.save(comment);

        Post post = comment.getPost();
        if (post != null) {
            postRepository.decrementCommentCount(post.getId());
        }
        PulseItem pulseItem = comment.getPulseItem();
        if (pulseItem != null) {
            pulseItemRepository.decrementCommentCount(pulseItem.getId());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CommentResponse> getMyComments(String email, Pageable pageable) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Page<Comment> comments = commentRepository.findByUserIdAndStatus(user.getId(), CommentStatus.ACTIVE, pageable);
        return comments.map(c -> {
            CommentResponse resp = mapToResponse(c, user);
            resp.setIsReply(c.getParentComment() != null);
            if (c.getPost() != null) {
                String title = c.getPost().getTitle();
                if (title == null || title.isBlank()) {
                    title = c.getPost().getOriginalContent();
                }
                if (title != null && title.length() > 60) {
                    title = title.substring(0, 57) + "...";
                }
                resp.setPostTitle(title);
                resp.setTopic(c.getPost().getTopic());
            } else if (c.getCustomTopic() != null) {
                resp.setTopicTitle(c.getCustomTopic().getLabel() != null ? c.getCustomTopic().getLabel() : c.getCustomTopic().getName());
                resp.setTopic(c.getCustomTopic().getName());
            }
            return resp;
        });
    }

    private void validateNewComment(CreateCommentRequest request) {
        boolean hasText = request != null && request.getContent() != null && !request.getContent().trim().isEmpty();
        boolean hasImage = request != null && request.getImageUrl() != null && !request.getImageUrl().trim().isEmpty();
        if (!hasText && !hasImage) {
            throw new IllegalArgumentException("Comment text or image is required");
        }
        if (!hasText) request.setContent("");
        if (hasImage) {
            String canonicalMediaUrl = com.mka.util.MediaUrlUtils.validateAndCanonicalizeMediaUrl(request.getImageUrl());
            request.setImageUrl(canonicalMediaUrl);
        }
    }

    private void moderateTextIfPresent(User user, CreateCommentRequest request) {
        if (request.getContent() != null && !request.getContent().trim().isEmpty()) {
            aiService.moderateContent(user, request.getContent(), "COMMENT");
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

    private CommentResponse mapToResponse(Comment comment, User currentUser) {
        String userLang = "EN";
        if (currentUser != null) {
            Profile profile = profileRepository.findByUser(currentUser).orElse(null);
            if (profile != null && profile.getPreferredLanguage() != null) {
                userLang = profile.getPreferredLanguage();
            }
        }

        String translated = comment.getOriginalContent();
        if (userLang != null && !userLang.equalsIgnoreCase(comment.getOriginalLanguage())) {
            try {
                TranslationResponse resp = translationService.translateForDisplay(
                        comment.getOriginalContent(),
                        comment.getOriginalLanguage(),
                        userLang
                );
                if (resp != null && resp.getTranslatedText() != null) {
                    translated = resp.getTranslatedText();
                }
            } catch (Exception ex) {
                // Fallback gracefully to original text on translation failure
            }
        }

        Map<ReactionType, Long> reactionCounts = new EnumMap<>(ReactionType.class);
        for (ReactionType type : ReactionType.values()) {
            long count = commentReactionRepository.countByCommentIdAndReactionType(comment.getId(), type);
            if (count > 0) {
                reactionCounts.put(type, count);
            }
        }

        boolean isLiked = currentUser != null && commentLikeRepository.existsByCommentIdAndUserId(comment.getId(), currentUser.getId());

        Profile authorProfile = comment.getUser() != null ? profileRepository.findByUser(comment.getUser()).orElse(null) : null;
        String handle = resolveSafeDisplayUsername(authorProfile, null, comment.getUser());
        boolean isOwner = currentUser != null && comment.getUser() != null && currentUser.getId().equals(comment.getUser().getId());

        return CommentResponse.builder()
                .id(comment.getId())
                .postId(comment.getPost() != null ? comment.getPost().getId() : null)
                .topicId(comment.getCustomTopic() != null ? comment.getCustomTopic().getId() : null)
                .pulseItemId(comment.getPulseItem() != null ? comment.getPulseItem().getId() : null)
                .parentCommentId(comment.getParentComment() != null ? comment.getParentComment().getId() : null)
                .authorId(isOwner && comment.getUser() != null ? comment.getUser().getId() : null)
                .isOwnComment(isOwner)
                .username(handle)
                .authorUsername(handle)
                .authorAvatar(comment.getAuthorAvatar())
                .originalContent(comment.getOriginalContent())
                .translatedContent(translated)
                .imageUrl(com.mka.util.MediaUrlUtils.toCanonicalRelativeUrl(comment.getImageUrl()))
                .originalLanguage(comment.getOriginalLanguage())
                .displayLanguage(userLang != null ? userLang : comment.getOriginalLanguage())
                .likeCount(comment.getLikeCount() != null ? comment.getLikeCount() : 0L)
                .reactionCounts(reactionCounts)
                .isLikedByCurrentUser(isLiked)
                .createdAt(comment.getCreatedAt())
                .build();
    }
}
