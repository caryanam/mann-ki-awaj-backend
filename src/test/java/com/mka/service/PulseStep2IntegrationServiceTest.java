package com.mka.service;

import com.mka.dto.request.CreateCommentRequest;
import com.mka.dto.request.CreatePostRequest;
import com.mka.dto.response.CommentResponse;
import com.mka.dto.response.PostResponse;
import com.mka.entity.*;
import com.mka.enums.*;
import com.mka.exception.ResourceNotFoundException;
import com.mka.repository.*;
import com.mka.service.impl.CommentServiceImpl;
import com.mka.service.impl.PostServiceImpl;
import com.mka.translation.service.TranslationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PulseStep2IntegrationServiceTest {

    // CommentServiceImpl mocks
    @Mock
    private CommentRepository commentRepository;
    @Mock
    private CustomTopicRepository customTopicRepository;
    @Mock
    private PostRepository postRepository;
    @Mock
    private PulseItemRepository pulseItemRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProfileRepository profileRepository;
    @Mock
    private CommentLikeRepository commentLikeRepository;
    @Mock
    private CommentReactionRepository commentReactionRepository;
    @Mock
    private AiService aiService;
    @Mock
    private NotificationService notificationService;
    @Mock
    private TranslationService translationService;

    // PostServiceImpl mocks
    @Mock
    private PostLikeRepository postLikeRepository;
    @Mock
    private PostReactionRepository postReactionRepository;
    @Mock
    private SavedPostRepository savedPostRepository;
    @Mock
    private MusicTrackRepository musicTrackRepository;
    @Mock
    private PulseReactionRepository pulseReactionRepository;

    private CommentServiceImpl commentService;
    private PostServiceImpl postService;

    private User testUser;
    private User authorUser;
    private Profile testProfile;
    private PulseItem publishedPulseItem;
    private PulseItem hiddenPulseItem;
    private PulseItem scheduledPulseItem;
    private Post testPost;

    @BeforeEach
    void setUp() {
        commentService = new CommentServiceImpl(
                commentRepository,
                customTopicRepository,
                postRepository,
                pulseItemRepository,
                userRepository,
                profileRepository,
                commentLikeRepository,
                commentReactionRepository,
                aiService,
                notificationService,
                translationService
        );

        postService = new PostServiceImpl(
                postRepository,
                userRepository,
                profileRepository,
                postLikeRepository,
                postReactionRepository,
                savedPostRepository,
                aiService,
                translationService,
                customTopicRepository,
                commentRepository,
                commentReactionRepository,
                commentLikeRepository,
                musicTrackRepository,
                pulseItemRepository,
                pulseReactionRepository
        );

        testUser = User.builder().id(1L).email("user@example.com").fullName("User One").active(true).build();
        authorUser = User.builder().id(2L).email("author@example.com").fullName("Author Two").active(true).build();
        testProfile = Profile.builder().id(1L).user(testUser).avatar("avatar1.png").preferredLanguage("EN").build();

        publishedPulseItem = PulseItem.builder()
                .id(100L)
                .title("Tech Breakthrough")
                .summary("Tech Breakthrough Summary")
                .content("Tech Breakthrough Full Content")
                .sourceName("TechNews")
                .topic("TECH")
                .publicationStatus(PublicationStatus.PUBLISHED)
                .placement(PulsePlacement.NORMAL_FEED)
                .moderationStatus(ModerationStatus.VISIBLE)
                .publishedAt(Instant.now().minus(2, ChronoUnit.HOURS))
                .commentCount(5L)
                .likeCount(10L)
                .takeCount(2L)
                .build();

        hiddenPulseItem = PulseItem.builder()
                .id(101L)
                .title("Hidden Pulse")
                .publicationStatus(PublicationStatus.PUBLISHED)
                .moderationStatus(ModerationStatus.HIDDEN)
                .publishedAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .build();

        scheduledPulseItem = PulseItem.builder()
                .id(102L)
                .title("Scheduled Pulse")
                .publicationStatus(PublicationStatus.PUBLISHED)
                .moderationStatus(ModerationStatus.VISIBLE)
                .publishedAt(Instant.now().plus(2, ChronoUnit.HOURS)) // in the future
                .build();

        testPost = Post.builder()
                .id(50L)
                .user(testUser)
                .title("Standard Post")
                .originalContent("Content of standard post")
                .topic("TECH")
                .status(PostStatus.ACTIVE)
                .createdAt(Instant.now().minus(3, ChronoUnit.HOURS))
                .build();
    }

    // ==========================================
    // 1. JOIN DISCUSSION: COMMENT INTEGRATION
    // ==========================================

    @Test
    @DisplayName("Create Pulse Comment directly linked to PulseItem")
    void testCreatePulseComment_Success() {
        CreateCommentRequest request = CreateCommentRequest.builder()
                .content("Insightful discussion point")
                .originalLanguage("EN")
                .build();

        when(userRepository.findByEmail(testUser.getEmail())).thenReturn(Optional.of(testUser));
        when(pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                100L, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE))
                .thenReturn(Optional.of(publishedPulseItem));
        when(profileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));
        when(commentRepository.save(any(Comment.class))).thenAnswer(invocation -> {
            Comment c = invocation.getArgument(0);
            c.setId(200L);
            return c;
        });

        CommentResponse response = commentService.createPulseComment(testUser.getEmail(), 100L, request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(200L);
        assertThat(response.getPulseItemId()).isEqualTo(100L);
        assertThat(response.getPostId()).isNull();
        assertThat(response.getTopicId()).isNull();
        assertThat(response.getOriginalContent()).isEqualTo("Insightful discussion point");

        verify(pulseItemRepository, times(1)).incrementCommentCount(100L);
        verify(postRepository, never()).incrementCommentCount(anyLong());
        verify(aiService, times(1)).moderateContent(eq(testUser), eq("Insightful discussion point"), eq("COMMENT"));
    }

    @Test
    @DisplayName("Prevent comment creation on hidden or scheduled Pulse items")
    void testCreatePulseComment_HiddenOrScheduled_Rejected() {
        CreateCommentRequest request = CreateCommentRequest.builder().content("Comment").build();

        when(userRepository.findByEmail(testUser.getEmail())).thenReturn(Optional.of(testUser));
        when(pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                101L, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> commentService.createPulseComment(testUser.getEmail(), 101L, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Pulse item not found or not available for discussion");

        when(pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                102L, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE))
                .thenReturn(Optional.of(scheduledPulseItem));

        assertThatThrownBy(() -> commentService.createPulseComment(testUser.getEmail(), 102L, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Pulse item not found or not available for discussion");

        verify(commentRepository, never()).save(any());
        verify(pulseItemRepository, never()).incrementCommentCount(anyLong());
    }

    @Test
    @DisplayName("Reply to Pulse Comment normalizes nesting to root comment and sends safe notification")
    void testReplyToPulseComment_NormalizesNestingAndNotifies() {
        Comment rootComment = Comment.builder()
                .id(200L)
                .pulseItem(publishedPulseItem)
                .user(authorUser)
                .originalContent("Root comment")
                .status(CommentStatus.ACTIVE)
                .build();

        Comment existingReply = Comment.builder()
                .id(201L)
                .pulseItem(publishedPulseItem)
                .parentComment(rootComment)
                .user(authorUser)
                .originalContent("First reply")
                .status(CommentStatus.ACTIVE)
                .build();

        CreateCommentRequest request = CreateCommentRequest.builder()
                .content("Second reply replying to first reply")
                .build();

        when(userRepository.findByEmail(testUser.getEmail())).thenReturn(Optional.of(testUser));
        when(commentRepository.findByIdAndStatus(201L, CommentStatus.ACTIVE)).thenReturn(Optional.of(existingReply));
        when(profileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));
        when(commentRepository.save(any(Comment.class))).thenAnswer(invocation -> {
            Comment c = invocation.getArgument(0);
            c.setId(202L);
            return c;
        });

        CommentResponse response = commentService.replyToComment(testUser.getEmail(), 201L, request);

        assertThat(response).isNotNull();
        assertThat(response.getParentCommentId()).isEqualTo(200L); // Normalized to rootComment!
        assertThat(response.getPulseItemId()).isEqualTo(100L); // Inherited pulse item!
        assertThat(response.getPostId()).isNull();

        verify(pulseItemRepository, times(1)).incrementCommentCount(100L);
        verify(postRepository, never()).incrementCommentCount(anyLong());

        // Verify notification target is pulseItem.getId() without NPE
        verify(notificationService, times(1)).createNotification(
                eq(authorUser),
                eq(testUser),
                anyString(),
                eq(NotificationType.REPLY),
                anyString(),
                eq(100L) // Pulse item ID passed as targetId!
        );
    }

    @Test
    @DisplayName("Delete Pulse comment decrements PulseItem commentCount")
    void testDeletePulseComment_DecrementsCounter() {
        Comment pulseComment = Comment.builder()
                .id(200L)
                .pulseItem(publishedPulseItem)
                .user(testUser)
                .status(CommentStatus.ACTIVE)
                .build();

        when(userRepository.findByEmail(testUser.getEmail())).thenReturn(Optional.of(testUser));
        when(commentRepository.findActiveForUpdate(200L, CommentStatus.ACTIVE)).thenReturn(Optional.of(pulseComment));

        commentService.deleteComment(testUser.getEmail(), 200L);

        assertThat(pulseComment.getStatus()).isEqualTo(CommentStatus.DELETED);
        verify(commentRepository, times(1)).save(pulseComment);
        verify(pulseItemRepository, times(1)).decrementCommentCount(100L);
        verify(postRepository, never()).decrementCommentCount(anyLong());
    }

    // ==========================================
    // 2. WRITE YOUR TAKE: POST INTEGRATION
    // ==========================================

    @Test
    @DisplayName("Write Your Take validates published Pulse, links Post, and increments takeCount")
    void testWriteYourTake_Success() {
        CreatePostRequest request = CreatePostRequest.builder()
                .content("My perspective on this tech news")
                .pulseItemId(100L)
                .topic("TECH")
                .build();

        when(userRepository.findByEmail(testUser.getEmail())).thenReturn(Optional.of(testUser));
        when(pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                100L, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE))
                .thenReturn(Optional.of(publishedPulseItem));
        when(postRepository.findByPulseItemIdAndStatus(eq(100L), eq(PostStatus.ACTIVE), any(PageRequest.class)))
                .thenReturn(Page.empty());
        when(profileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));
        when(postRepository.save(any(Post.class))).thenAnswer(invocation -> {
            Post p = invocation.getArgument(0);
            p.setId(500L);
            return p;
        });

        PostResponse response = postService.createPost(testUser.getEmail(), request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(500L);
        assertThat(response.getPulseItemId()).isEqualTo(100L);
        assertThat(response.getOriginalContent()).isEqualTo("My perspective on this tech news");

        verify(pulseItemRepository, times(1)).incrementTakeCount(100L);
        verify(aiService, times(1)).moderateContent(eq(testUser), eq("Content: My perspective on this tech news"), eq("POST"));
    }

    @Test
    @DisplayName("Write Your Take rejects unpublished or hidden Pulse items")
    void testWriteYourTake_UnpublishedOrHidden_Rejected() {
        CreatePostRequest request = CreatePostRequest.builder()
                .content("My take")
                .pulseItemId(101L)
                .build();

        when(userRepository.findByEmail(testUser.getEmail())).thenReturn(Optional.of(testUser));
        when(pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                101L, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.createPost(testUser.getEmail(), request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Pulse item not found or not available for takes");

        verify(postRepository, never()).save(any());
        verify(pulseItemRepository, never()).incrementTakeCount(anyLong());
    }

    @Test
    @DisplayName("Write Your Take retry idempotency prevents duplicate counter increments")
    void testWriteYourTake_RetryIdempotency() {
        CreatePostRequest request = CreatePostRequest.builder()
                .content("My exact perspective")
                .pulseItemId(100L)
                .build();

        Post existingRecentTake = Post.builder()
                .id(501L)
                .user(testUser)
                .pulseItem(publishedPulseItem)
                .originalContent("My exact perspective")
                .status(PostStatus.ACTIVE)
                .createdAt(Instant.now().minusSeconds(5)) // within 15 seconds
                .build();

        when(userRepository.findByEmail(testUser.getEmail())).thenReturn(Optional.of(testUser));
        when(pulseItemRepository.findByIdAndPublicationStatusAndModerationStatus(
                100L, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE))
                .thenReturn(Optional.of(publishedPulseItem));
        when(postRepository.findByPulseItemIdAndStatus(eq(100L), eq(PostStatus.ACTIVE), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(existingRecentTake)));
        when(profileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        PostResponse response = postService.createPost(testUser.getEmail(), request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(501L);
        verify(postRepository, never()).save(any());
        verify(pulseItemRepository, never()).incrementTakeCount(anyLong()); // Deduplicated!
    }

    @Test
    @DisplayName("Delete Post linked to Pulse decrements takeCount")
    void testDeletePostLinkedToPulse_DecrementsTakeCount() {
        Post takePost = Post.builder()
                .id(500L)
                .user(testUser)
                .pulseItem(publishedPulseItem)
                .status(PostStatus.ACTIVE)
                .build();

        when(userRepository.findByEmail(testUser.getEmail())).thenReturn(Optional.of(testUser));
        when(postRepository.findByIdAndStatus(500L, PostStatus.ACTIVE)).thenReturn(Optional.of(takePost));

        postService.deletePost(testUser.getEmail(), 500L);

        assertThat(takePost.getStatus()).isEqualTo(PostStatus.DELETED);
        verify(postRepository, times(1)).save(takePost);
        verify(pulseItemRepository, times(1)).decrementTakeCount(100L);
    }

    // ==========================================
    // 3. MIXED FEED INTEGRATION
    // ==========================================

    @Test
    @DisplayName("Mixed Feed merges Posts and Pulse discussions with PULSE_DISCUSSION type and sorted deterministically")
    void testGetFeed_MixedFeed_IncludesPulseDiscussion() {
        Pageable pageable = PageRequest.of(0, 10);

        Page<Post> posts = new PageImpl<>(List.of(testPost));
        Page<PulseItem> pulseItems = new PageImpl<>(List.of(publishedPulseItem));

        when(postRepository.findByStatus(eq(PostStatus.ACTIVE), any(Pageable.class))).thenReturn(posts);
        lenient().when(commentRepository.findByCustomTopicIsNotNullAndParentCommentIsNullAndStatus(eq(CommentStatus.ACTIVE), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(pulseItemRepository.findByPublicationStatusAndPlacementAndModerationStatusAndPublishedAtBefore(
                eq(PublicationStatus.PUBLISHED),
                eq(PulsePlacement.NORMAL_FEED),
                eq(ModerationStatus.VISIBLE),
                any(Instant.class),
                any(Pageable.class)
        )).thenReturn(pulseItems);

        when(profileRepository.findByUserIdIn(anyList())).thenReturn(List.of(testProfile));
        when(postReactionRepository.findReactionCountsByPostIdIn(anyList())).thenReturn(Collections.emptyList());
        when(pulseReactionRepository.findReactionCountsByPulseItemIdIn(anyList())).thenReturn(Collections.emptyList());

        Page<PostResponse> result = postService.getFeed(null, null, pageable);

        assertThat(result).isNotNull();
        assertThat(result.getTotalElements()).isEqualTo(2); // 1 post + 1 pulse item

        List<PostResponse> content = result.getContent();
        assertThat(content).hasSize(2);

        // Verify Pulse Discussion item mapping
        PostResponse pulseCard = content.stream()
                .filter(p -> "PULSE_DISCUSSION".equals(p.getFeedItemType()))
                .findFirst()
                .orElse(null);

        assertThat(pulseCard).isNotNull();
        assertThat(pulseCard.getFeedItemId()).isEqualTo("PULSE_100");
        assertThat(pulseCard.getPostId()).isEqualTo("PULSE_100");
        assertThat(pulseCard.getPulseItemId()).isEqualTo(100L);
        assertThat(pulseCard.getTitle()).isEqualTo("Tech Breakthrough");
        assertThat(pulseCard.getUsername()).isEqualTo("TechNews"); // Real source name, not fake author
        assertThat(pulseCard.getAuthorId()).isNull(); // Author is not fabricated
        assertThat(pulseCard.getCommentCount()).isEqualTo(5L);
        assertThat(pulseCard.getLikeCount()).isEqualTo(10L);

        // Verify standard post is preserved
        PostResponse postCard = content.stream()
                .filter(p -> "POST".equals(p.getFeedItemType()))
                .findFirst()
                .orElse(null);
        assertThat(postCard).isNotNull();
        assertThat(postCard.getFeedItemId()).isEqualTo("POST_50");
    }

    @Test
    @DisplayName("Mixed Feed with topic filter passes topic to Pulse repository")
    void testGetFeed_TopicFilter() {
        Pageable pageable = PageRequest.of(0, 10);

        when(postRepository.findByStatusAndTopicIgnoreCase(eq(PostStatus.ACTIVE), eq("TECH"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(testPost)));
        when(commentRepository.findByCustomTopicNameIgnoreCaseAndParentCommentIsNullAndStatus(eq("TECH"), eq(CommentStatus.ACTIVE), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(pulseItemRepository.findByTopicIgnoreCaseAndPublicationStatusAndPlacementAndModerationStatusAndPublishedAtBefore(
                eq("TECH"),
                eq(PublicationStatus.PUBLISHED),
                eq(PulsePlacement.NORMAL_FEED),
                eq(ModerationStatus.VISIBLE),
                any(Instant.class),
                any(Pageable.class)
        )).thenReturn(Page.empty());

        when(profileRepository.findByUserIdIn(anyList())).thenReturn(List.of(testProfile));
        when(postReactionRepository.findReactionCountsByPostIdIn(anyList())).thenReturn(Collections.emptyList());

        Page<PostResponse> result = postService.getFeed(null, "TECH", pageable);

        assertThat(result).isNotNull();
        verify(pulseItemRepository, times(1)).findByTopicIgnoreCaseAndPublicationStatusAndPlacementAndModerationStatusAndPublishedAtBefore(
                eq("TECH"),
                eq(PublicationStatus.PUBLISHED),
                eq(PulsePlacement.NORMAL_FEED),
                eq(ModerationStatus.VISIBLE),
                any(Instant.class),
                any(Pageable.class)
        );
    }
}
