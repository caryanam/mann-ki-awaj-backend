package com.mka.controller;

import com.mka.dto.response.ApiResponse;
import com.mka.dto.response.PostResponse;
import com.mka.dto.response.PulseItemResponse;
import com.mka.service.PulseDiscoveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping({"/api/v1/pulse", "/api/pulse", "/api/pulse-items", "/api/v1/pulse-items"})
@Tag(name = "Pulse Discovery", description = "Public Discovery APIs for Awaaj Pulse Community Discussions")
@RequiredArgsConstructor
public class PulseDiscoveryController {

    private final PulseDiscoveryService discoveryService;

    @GetMapping("/featured")
    @Operation(summary = "Get active featured Pulse items for discovery carousel/hero")
    public ResponseEntity<ApiResponse<List<PulseItemResponse>>> getFeatured(
            @RequestParam(defaultValue = "10") int limit) {

        List<PulseItemResponse> featured = discoveryService.getFeaturedPulseItems(limit);
        return ResponseEntity.ok(ApiResponse.success("Featured Pulse items retrieved successfully", featured));
    }

    @GetMapping
    @Operation(summary = "List public Pulse discussion items with optional topic filter")
    public ResponseEntity<ApiResponse<Page<PulseItemResponse>>> getPulseItems(
            @RequestParam(required = false) String topic,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<PulseItemResponse> items = discoveryService.getPublicPulseItems(
                topic, PageRequest.of(safePage, safeSize, Sort.by("publishedAt").descending()));

        return ResponseEntity.ok(ApiResponse.success("Pulse items retrieved successfully", items));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get single published and visible Pulse item details with engagement metrics")
    public ResponseEntity<ApiResponse<PulseItemResponse>> getPulseItemById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Pulse item retrieved successfully", discoveryService.getPublicPulseItemById(id)));
    }

    @GetMapping("/{id}/takes")
    @Operation(summary = "Get community user takes associated with a Pulse item")
    public ResponseEntity<ApiResponse<Page<PostResponse>>> getPulseTakes(
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.mka.config.UserPrincipal principal,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        String email = principal != null ? principal.getUsername() : null;
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<PostResponse> takes = discoveryService.getPulseTakes(
                email, id, PageRequest.of(safePage, safeSize, Sort.by("createdAt").descending()));

        return ResponseEntity.ok(ApiResponse.success("Pulse user takes retrieved successfully", takes));
    }

    @PostMapping("/{id}/react")
    @Operation(summary = "React to a Pulse item (e.g. LIKE, HEART, AGREE, DISAGREE)")
    public ResponseEntity<ApiResponse<PulseItemResponse>> reactToPulseItem(
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.mka.config.UserPrincipal principal,
            @PathVariable Long id,
            @jakarta.validation.Valid @RequestBody com.mka.dto.request.ReactionRequest request) {

        PulseItemResponse updated = discoveryService.reactToPulseItem(principal.getUsername(), id, request);
        return ResponseEntity.ok(ApiResponse.success("Reaction updated successfully", updated));
    }

    @DeleteMapping("/{id}/react")
    @Operation(summary = "Remove user reaction from a Pulse item")
    public ResponseEntity<ApiResponse<PulseItemResponse>> removeReaction(
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.mka.config.UserPrincipal principal,
            @PathVariable Long id) {

        PulseItemResponse updated = discoveryService.removeReaction(principal.getUsername(), id);
        return ResponseEntity.ok(ApiResponse.success("Reaction removed successfully", updated));
    }

    @PostMapping("/{id}/like")
    @Operation(summary = "Toggle like on a Pulse item")
    public ResponseEntity<ApiResponse<PulseItemResponse>> toggleLike(
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.mka.config.UserPrincipal principal,
            @PathVariable Long id) {

        PulseItemResponse updated = discoveryService.toggleLike(principal.getUsername(), id);
        return ResponseEntity.ok(ApiResponse.success("Pulse item like toggled successfully", updated));
    }
}
