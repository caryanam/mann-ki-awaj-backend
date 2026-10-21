package com.mka.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mka.config.CustomUserDetailsService;
import com.mka.config.JwtFilter;
import com.mka.config.JwtService;
import com.mka.config.SecurityConfig;
import com.mka.dto.request.DeletePulseItemRequest;
import com.mka.exception.GlobalExceptionHandler;
import com.mka.exception.ResourceNotFoundException;
import com.mka.service.PulseItemAdminService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminPulseItemController.class)
@Import({SecurityConfig.class, JwtFilter.class, GlobalExceptionHandler.class})
@DisplayName("AdminPulseItemController - HTTP Routing and Authorization Tests")
class AdminPulseItemControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PulseItemAdminService itemAdminService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @MockitoBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    @DisplayName("Unauthenticated request to DELETE /api/v1/admin/pulse/items/{id} returns 401 Unauthorized")
    void unauthenticatedDeleteReturns401() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/pulse/items/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DeletePulseItemRequest("Some reason"))))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(itemAdminService);
    }

    @Test
    @DisplayName("Non-admin request (ROLE_USER) to DELETE /api/v1/admin/pulse/items/{id} returns 403 Forbidden")
    @WithMockUser(username = "regular_user@example.com", roles = "USER")
    void nonAdminDeleteReturns403() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/pulse/items/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DeletePulseItemRequest("Some reason"))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(itemAdminService);
    }

    @Test
    @DisplayName("Admin request to DELETE /api/v1/admin/pulse/items/{id} with JSON body reason returns 200 OK")
    @WithMockUser(username = "admin@awaaj.in", roles = "ADMIN")
    void adminDeleteWithBodyReasonReturns200() throws Exception {
        DeletePulseItemRequest request = new DeletePulseItemRequest("Obsolete news replaced by newer editorial coverage");

        mockMvc.perform(delete("/api/v1/admin/pulse/items/101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Pulse item permanently deleted successfully"));

        verify(itemAdminService).deletePulseItemPermanently(
                eq(101L),
                eq("admin@awaaj.in"),
                eq("Obsolete news replaced by newer editorial coverage")
        );
    }

    @Test
    @DisplayName("Admin request to DELETE /api/v1/admin/pulse/items/{id} with query param reason returns 200 OK")
    @WithMockUser(username = "admin@awaaj.in", roles = "ADMIN")
    void adminDeleteWithQueryParamReasonReturns200() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/pulse/items/102")
                        .param("reason", "Editorial retraction query parameter"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(itemAdminService).deletePulseItemPermanently(
                eq(102L),
                eq("admin@awaaj.in"),
                eq("Editorial retraction query parameter")
        );
    }

    @Test
    @DisplayName("Legacy route DELETE /api/admin/pulse/items/{id} also correctly routes and returns 200 OK")
    @WithMockUser(username = "admin@awaaj.in", roles = "ADMIN")
    void adminDeleteLegacyRouteReturns200() throws Exception {
        mockMvc.perform(delete("/api/admin/pulse/items/103")
                        .param("reason", "Testing legacy route mapping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(itemAdminService).deletePulseItemPermanently(
                eq(103L),
                eq("admin@awaaj.in"),
                eq("Testing legacy route mapping")
        );
    }

    @Test
    @DisplayName("Admin request with blank/missing reason returns 400 Bad Request with validation error")
    @WithMockUser(username = "admin@awaaj.in", roles = "ADMIN")
    void adminDeleteWithBlankReasonReturns400() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/pulse/items/104")
                        .param("reason", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Deletion reason is required"));

        verifyNoInteractions(itemAdminService);
    }

    @Test
    @DisplayName("Admin request with reason exceeding 500 characters returns 400 Bad Request")
    @WithMockUser(username = "admin@awaaj.in", roles = "ADMIN")
    void adminDeleteWithOversizedReasonReturns400() throws Exception {
        String longReason = "a".repeat(501);

        mockMvc.perform(delete("/api/v1/admin/pulse/items/105")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DeletePulseItemRequest(longReason))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(itemAdminService);
    }

    @Test
    @DisplayName("When item does not exist, DELETE returns 404 Not Found")
    @WithMockUser(username = "admin@awaaj.in", roles = "ADMIN")
    void adminDeleteMissingItemReturns404() throws Exception {
        doThrow(new ResourceNotFoundException("Pulse item not found with id: 999"))
                .when(itemAdminService).deletePulseItemPermanently(eq(999L), anyString(), anyString());

        mockMvc.perform(delete("/api/v1/admin/pulse/items/999")
                        .param("reason", "Trying to delete non-existent item"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Pulse item not found with id: 999"));
    }
}
