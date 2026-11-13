package com.mka.service;

import com.mka.entity.*;
import com.mka.enums.CommentStatus;
import com.mka.enums.NotificationType;
import com.mka.enums.PostStatus;
import com.mka.enums.Role;
import com.mka.repository.*;
import com.mka.service.impl.LikeServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LikeServiceImplTest {

    @Mock
    private PostLikeRepository postLikeRepository;

    @Mock
    private CommentLikeRepository commentLikeRepository;

    @Mock
    private PostRepository postRepository;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProfileRepository profileRepository;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private LikeServiceImpl likeService;

    private User liker;
    private User author;
    private Post post;
    private Comment comment;

    @BeforeEach
    void setUp() {
        liker = User.builder()
                .id(1L)
                .email("liker@test.com")
                .fullName("Liker User")
                .role(Role.USER)
                .active(true)
                .build();

        author = User.builder()
                .id(2L)
                .email("author@test.com")
                .fullName("Author User")
                .role(Role.USER)
                .active(true)
                .build();

        post = Post.builder()
                .id(100L)
                .user(author)
                .status(PostStatus.ACTIVE)
                .build();

        comment = Comment.builder()
                .id(200L)
                .user(author)
                .post(post)
                .status(CommentStatus.ACTIVE)
                .build();
    }

    @Test
    @DisplayName("likeComment creates notification with POST_LIKE notification type instead of COMMENT")
    void testLikeCommentCreatesPostLikeNotification() {
        when(userRepository.findByEmail("liker@test.com")).thenReturn(Optional.of(liker));
        when(commentRepository.findActiveForUpdate(200L, CommentStatus.ACTIVE)).thenReturn(Optional.of(comment));
        when(commentLikeRepository.existsByCommentIdAndUserId(200L, 1L)).thenReturn(false);
        when(profileRepository.findByUser(liker)).thenReturn(Optional.empty());

        likeService.likeComment("liker@test.com", 200L);

        verify(commentLikeRepository, times(1)).save(any(CommentLike.class));
        verify(commentRepository, times(1)).incrementLikeCount(200L);

        // Verify that notification type is POST_LIKE and NOT COMMENT
        verify(notificationService, times(1)).createNotification(
                eq(author),
                eq(liker),
                isNull(),
                eq(NotificationType.POST_LIKE),
                contains("liked your comment"),
                eq(200L)
        );
        verify(notificationService, never()).createNotification(
                any(), any(), any(), eq(NotificationType.COMMENT), any(), any()
        );
    }

    @Test
    @DisplayName("likePost creates notification with POST_LIKE notification type")
    void testLikePostCreatesPostLikeNotification() {
        when(userRepository.findByEmail("liker@test.com")).thenReturn(Optional.of(liker));
        when(postRepository.findActiveForUpdate(100L, PostStatus.ACTIVE)).thenReturn(Optional.of(post));
        when(postLikeRepository.existsByPostIdAndUserId(100L, 1L)).thenReturn(false);
        when(profileRepository.findByUser(liker)).thenReturn(Optional.empty());

        likeService.likePost("liker@test.com", 100L);

        verify(postLikeRepository, times(1)).save(any(PostLike.class));
        verify(postRepository, times(1)).incrementLikeCount(100L);

        verify(notificationService, times(1)).createNotification(
                eq(author),
                eq(liker),
                isNull(),
                eq(NotificationType.POST_LIKE),
                contains("liked your post"),
                eq(100L)
        );
    }

    @Test
    @DisplayName("Liking own comment does not create self notification")
    void testLikeOwnCommentDoesNotNotify() {
        when(userRepository.findByEmail("author@test.com")).thenReturn(Optional.of(author));
        when(commentRepository.findActiveForUpdate(200L, CommentStatus.ACTIVE)).thenReturn(Optional.of(comment));
        when(commentLikeRepository.existsByCommentIdAndUserId(200L, 2L)).thenReturn(false);

        likeService.likeComment("author@test.com", 200L);

        verify(commentLikeRepository, times(1)).save(any(CommentLike.class));
        verifyNoInteractions(notificationService);
    }
}
