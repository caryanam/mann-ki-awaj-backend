package com.mka.controller;

import com.mka.config.UserPrincipal;
import com.mka.dto.response.ApiResponse;
import com.mka.dto.response.NotificationResponse;
import com.mka.entity.User;
import com.mka.enums.NotificationType;
import com.mka.enums.Role;
import com.mka.service.NotificationService;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationControllerTest {

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private NotificationController notificationController;

    private User testUser;
    private UserPrincipal testUserPrincipal;
    private org.springframework.security.core.userdetails.User adminUserDetails;

    @BeforeEach
    void setUp() {
        testUser = User.builder()
                .id(4L)
                .email("aarav@awaazmanki.com")
                .role(Role.USER)
                .active(true)
                .build();
        testUserPrincipal = new UserPrincipal(testUser);

        adminUserDetails = new org.springframework.security.core.userdetails.User(
                "admin@gmail.com",
                "encodedPassword",
                true,
                true,
                true,
                true,
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
    }

    @Test
    @DisplayName("Admin UserDetails resolves username to email, not toString debug representation")
    void testAdminUnreadCountResolvesCleanEmail() {
        when(notificationService.getUnreadCount("admin@gmail.com")).thenReturn(0L);

        ResponseEntity<ApiResponse<Long>> response = notificationController.getUnreadCount(adminUserDetails);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(Boolean.TRUE.equals(response.getBody().getSuccess()));
        assertEquals(0L, response.getBody().getData());

        // Verify the argument passed to notificationService was clean "admin@gmail.com" and NOT a debug string
        verify(notificationService, times(1)).getUnreadCount("admin@gmail.com");
        verify(notificationService, never()).getUnreadCount(contains("org.springframework.security"));
    }

    @Test
    @DisplayName("Admin UserDetails retrieves notifications using clean email")
    void testAdminGetNotificationsResolvesCleanEmail() {
        when(notificationService.getUserNotifications(eq("admin@gmail.com"), any(PageRequest.class)))
                .thenReturn(Page.empty());

        ResponseEntity<ApiResponse<Page<NotificationResponse>>> response =
                notificationController.getUserNotifications(adminUserDetails, 0, 20);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(Boolean.TRUE.equals(response.getBody().getSuccess()));
        assertTrue(response.getBody().getData().isEmpty());

        verify(notificationService, times(1)).getUserNotifications(eq("admin@gmail.com"), any(PageRequest.class));
        verify(notificationService, never()).getUserNotifications(contains("org.springframework.security"), any());
    }

    @Test
    @DisplayName("Standard UserPrincipal unread count returns correctly")
    void testStandardUserPrincipalUnreadCount() {
        when(notificationService.getUnreadCount("aarav@awaazmanki.com")).thenReturn(3L);

        ResponseEntity<ApiResponse<Long>> response = notificationController.getUnreadCount(testUserPrincipal);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(3L, response.getBody().getData());

        verify(notificationService, times(1)).getUnreadCount("aarav@awaazmanki.com");
    }

    @Test
    @DisplayName("Standard UserPrincipal retrieves notification list successfully")
    void testStandardUserGetNotifications() {
        NotificationResponse item = NotificationResponse.builder()
                .id(16L)
                .userId(4L)
                .type(NotificationType.COMMENT)
                .message("@simran commented on your post")
                .isRead(false)
                .createdAt(Instant.now())
                .build();

        Page<NotificationResponse> page = new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1);
        when(notificationService.getUserNotifications(eq("aarav@awaazmanki.com"), any(PageRequest.class)))
                .thenReturn(page);

        ResponseEntity<ApiResponse<Page<NotificationResponse>>> response =
                notificationController.getUserNotifications(testUserPrincipal, 0, 20);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(1, response.getBody().getData().getTotalElements());
        assertEquals(16L, response.getBody().getData().getContent().get(0).getId());
    }

    @Test
    @DisplayName("Null or empty principal returns 0 unread count safely without exception")
    void testNullPrincipalReturnsZeroUnread() {
        ResponseEntity<ApiResponse<Long>> response = notificationController.getUnreadCount(null);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(0L, response.getBody().getData());
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("Null or empty principal returns empty Page safely without exception")
    void testNullPrincipalReturnsEmptyPage() {
        ResponseEntity<ApiResponse<Page<NotificationResponse>>> response =
                notificationController.getUserNotifications(null, 0, 20);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().getData().isEmpty());
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("Mark as read delegates to service with resolved username")
    void testMarkAsRead() {
        doNothing().when(notificationService).markAsRead("aarav@awaazmanki.com", 16L);

        ResponseEntity<ApiResponse<Void>> response = notificationController.markAsRead(testUserPrincipal, 16L);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(notificationService, times(1)).markAsRead("aarav@awaazmanki.com", 16L);
    }

    @Test
    @DisplayName("Mark all as read delegates to service with resolved username")
    void testMarkAllAsRead() {
        doNothing().when(notificationService).markAllAsRead("aarav@awaazmanki.com");

        ResponseEntity<ApiResponse<Void>> response = notificationController.markAllAsRead(testUserPrincipal);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(notificationService, times(1)).markAllAsRead("aarav@awaazmanki.com");
    }
}
