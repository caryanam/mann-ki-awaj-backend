package com.mka.controller;

import com.mka.config.UserPrincipal;
import com.mka.entity.CustomTopic;
import com.mka.entity.Profile;
import com.mka.entity.User;
import com.mka.enums.Role;
import com.mka.repository.CommentRepository;
import com.mka.repository.CustomTopicRepository;
import com.mka.repository.PostRepository;
import com.mka.repository.ProfileRepository;
import com.mka.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TopicControllerTest {

    @Mock
    private CustomTopicRepository customTopicRepository;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProfileRepository profileRepository;

    @Mock
    private PostRepository postRepository;

    @InjectMocks
    private TopicController topicController;

    private UserPrincipal principal;
    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = User.builder().id(1L).email("user@test.com").fullName("Test User").role(Role.USER).active(true).build();
        principal = new UserPrincipal(testUser);
    }

    @Test
    void testGetTopicStats_Guest_Returns200WithEmptyUserParticipated() {
        List<Object[]> postCounts = new ArrayList<>();
        postCounts.add(new Object[]{"LOVE", 5L});
        postCounts.add(new Object[]{"MENTAL_HEALTH", 10L});
        when(postRepository.countActivePostsGroupedByTopic()).thenReturn(postCounts);

        when(customTopicRepository.findAll()).thenReturn(List.of());

        List<Object[]> recentPosts = new ArrayList<>();
        recentPosts.add(new Object[]{"LOVE", 2L, 4L, 1L});
        when(postRepository.countRecentActivePostsGroupedByTopic(any(Instant.class))).thenReturn(recentPosts);

        ResponseEntity<Map<String, Object>> response = topicController.getTopicStats(null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue((Boolean) response.getBody().get("success"));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        assertNotNull(data);

        @SuppressWarnings("unchecked")
        Map<String, Long> counts = (Map<String, Long>) data.get("counts");
        assertEquals(5L, counts.get("LOVE"));
        assertEquals(10L, counts.get("MENTAL_HEALTH"));

        @SuppressWarnings("unchecked")
        Map<String, Long> scores = (Map<String, Long>) data.get("scores");
        // score for LOVE: 2 * 3 + 1 * 2 + 4 = 12
        assertEquals(12L, scores.get("LOVE"));

        @SuppressWarnings("unchecked")
        List<String> userTopics = (List<String>) data.get("userParticipatedTopics");
        assertTrue(userTopics.isEmpty());
    }

    @Test
    void testGetTopicStats_LoggedInUser_ReturnsUserParticipatedTopics() {
        when(userRepository.findByEmail("user@test.com")).thenReturn(Optional.of(testUser));
        when(postRepository.countActivePostsGroupedByTopic()).thenReturn(new ArrayList<>());
        when(customTopicRepository.findAll()).thenReturn(List.of());
        when(postRepository.countRecentActivePostsGroupedByTopic(any(Instant.class))).thenReturn(new ArrayList<>());
        when(postRepository.findDistinctTopicsByUserId(1L)).thenReturn(List.of("LOVE", "CAREER"));
        when(commentRepository.findDistinctCustomTopicIdsByUserId(1L)).thenReturn(new ArrayList<>());

        ResponseEntity<Map<String, Object>> response = topicController.getTopicStats(principal);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) response.getBody().get("data");
        @SuppressWarnings("unchecked")
        List<String> userTopics = (List<String>) data.get("userParticipatedTopics");
        assertEquals(2, userTopics.size());
        assertTrue(userTopics.contains("LOVE"));
        assertTrue(userTopics.contains("CAREER"));
    }

    @Test
    void testGetAllTopics_WithPagination_ReturnsPagedData() {
        CustomTopic topic1 = CustomTopic.builder().id(1L).name("TECH").label("Tech").build();
        when(customTopicRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(topic1), PageRequest.of(0, 10), 1));

        ResponseEntity<Map<String, Object>> response = topicController.getAllTopics(null, 0, 10);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(1L, response.getBody().get("totalElements"));
        assertEquals(1, response.getBody().get("totalPages"));
        assertEquals(0, response.getBody().get("currentPage"));
    }

    @Test
    void testGetAllTopics_WithoutPagination_ReturnsAll() {
        CustomTopic topic1 = CustomTopic.builder().id(1L).name("TECH").label("Tech").build();
        when(customTopicRepository.findAll()).thenReturn(List.of(topic1));

        ResponseEntity<Map<String, Object>> response = topicController.getAllTopics(null, null, null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        @SuppressWarnings("unchecked")
        List<?> data = (List<?>) response.getBody().get("data");
        assertEquals(1, data.size());
    }

    @Test
    void testGetMyTopics_Paginated_Success() {
        when(userRepository.findByEmail("user@test.com")).thenReturn(Optional.of(testUser));
        Profile profile = Profile.builder().user(testUser).username("testuser").build();
        when(profileRepository.findByUser(testUser)).thenReturn(Optional.of(profile));

        CustomTopic topic1 = CustomTopic.builder().id(10L).name("MYTOPIC").label("My Topic").build();
        when(customTopicRepository.findByCreatedByUsernameClean(eq("testuser"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(topic1), PageRequest.of(0, 5), 1));

        ResponseEntity<Map<String, Object>> response = topicController.getMyTopics(principal, 0, 5);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(1L, response.getBody().get("totalElements"));
    }

    @Test
    void testGetMyTopics_Unauthenticated_Returns401() {
        ResponseEntity<Map<String, Object>> response = topicController.getMyTopics(null, 0, 10);
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    }
}
