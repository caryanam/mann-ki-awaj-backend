package com.mka.controller;

import com.mka.dto.request.*;
import com.mka.dto.response.ApiResponse;
import com.mka.dto.response.PulseAuditLogResponse;
import com.mka.dto.response.PulseItemResponse;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import com.mka.service.PulseItemAdminService;
import com.mka.util.AdminSecurityUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping({"/api/admin/pulse/items", "/api/v1/admin/pulse/items"})
@Tag(name = "Admin Pulse Items", description = "Admin Editorial Management for Pulse Items, Curation, Placement & Moderation")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminPulseItemController {

    private final PulseItemAdminService itemAdminService;

    @GetMapping
    @Operation(summary = "List all Pulse items with editorial filter parameters")
    public ResponseEntity<ApiResponse<Page<PulseItemResponse>>> listPulseItems(
            @RequestParam(required = false) PublicationStatus publicationStatus,
            @RequestParam(required = false) PulsePlacement placement,
            @RequestParam(required = false) ModerationStatus moderationStatus,
            @RequestParam(required = false) String topic,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<PulseItemResponse> items = itemAdminService.getAdminPulseItems(
                publicationStatus, placement, moderationStatus, topic, PageRequest.of(safePage, safeSize, Sort.by("createdAt").descending()));

        return ResponseEntity.ok(ApiResponse.success("Pulse items retrieved successfully", items));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get detailed view of a Pulse item (any publication or moderation state)")
    public ResponseEntity<ApiResponse<PulseItemResponse>> getPulseItemById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Pulse item retrieved successfully", itemAdminService.getAdminPulseItemById(id)));
    }

    @PostMapping
    @Operation(summary = "Create an admin-authored Pulse item directly")
    public ResponseEntity<ApiResponse<PulseItemResponse>> createPulseItem(
            Authentication authentication,
            @Valid @RequestBody CreatePulseItemRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseItemResponse created = itemAdminService.createPulseItem(request, adminEmail);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Pulse item created successfully", created));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update content and topic attributes of a Pulse item")
    public ResponseEntity<ApiResponse<PulseItemResponse>> updatePulseItem(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdatePulseItemRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseItemResponse updated = itemAdminService.updatePulseItem(id, request, adminEmail);
        return ResponseEntity.ok(ApiResponse.success("Pulse item updated successfully", updated));
    }

    @PutMapping("/{id}/publication-status")
    @Operation(summary = "Transition publication status (DRAFT, SCHEDULED, PUBLISHED, REJECTED)")
    public ResponseEntity<ApiResponse<PulseItemResponse>> updatePublicationStatus(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdatePulseItemPublicationRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseItemResponse updated = itemAdminService.updatePublicationStatus(id, request, adminEmail);
        return ResponseEntity.ok(ApiResponse.success("Publication status updated successfully", updated));
    }

    @PutMapping("/{id}/placement")
    @Operation(summary = "Update placement (FEATURED_PULSE, NORMAL_FEED, UNLISTED) and priority")
    public ResponseEntity<ApiResponse<PulseItemResponse>> updatePlacement(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdatePulseItemPlacementRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseItemResponse updated = itemAdminService.updatePlacement(id, request, adminEmail);
        return ResponseEntity.ok(ApiResponse.success("Placement updated successfully", updated));
    }

    @PutMapping("/{id}/moderation-status")
    @Operation(summary = "Hide or restore moderated Pulse item")
    public ResponseEntity<ApiResponse<PulseItemResponse>> updateModerationStatus(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdatePulseItemModerationRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseItemResponse updated = itemAdminService.updateModerationStatus(id, request, adminEmail);
        return ResponseEntity.ok(ApiResponse.success("Moderation status updated successfully", updated));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete a Pulse item and cleanly decouple dependencies")
    public ResponseEntity<ApiResponse<Void>> deletePulseItem(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) DeletePulseItemRequest request,
            @RequestParam(required = false) String reason) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);

        String finalReason = null;
        if (request != null && request.getReason() != null && !request.getReason().isBlank()) {
            finalReason = request.getReason().trim();
        } else if (reason != null && !reason.isBlank()) {
            finalReason = reason.trim();
        }

        if (finalReason == null || finalReason.isBlank()) {
            throw new com.mka.exception.ValidationException("Deletion reason is required");
        }
        if (finalReason.length() > 500) {
            throw new com.mka.exception.ValidationException("Deletion reason cannot exceed 500 characters");
        }

        itemAdminService.deletePulseItemPermanently(id, adminEmail, finalReason);
        return ResponseEntity.ok(ApiResponse.success("Pulse item permanently deleted successfully", null));
    }

    @GetMapping("/{id}/audit-logs")
    @Operation(summary = "View audit history trail for a Pulse item")
    public ResponseEntity<ApiResponse<List<PulseAuditLogResponse>>> getAuditLogs(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Audit history retrieved", itemAdminService.getAuditLogs(id)));
    }
}
