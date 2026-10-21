package com.mka.controller;

import com.mka.dto.request.ApproveCandidateRequest;
import com.mka.dto.request.RejectCandidateRequest;
import com.mka.dto.response.ApiResponse;
import com.mka.dto.response.PulseCandidateResponse;
import com.mka.dto.response.PulseItemResponse;
import com.mka.enums.PublicationStatus;
import com.mka.service.PulseCandidateService;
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

@RestController
@RequestMapping({"/api/admin/pulse/candidates", "/api/v1/admin/pulse/candidates"})
@Tag(name = "Admin Pulse Candidates", description = "Editorial Review and Approval Workflow for Ingested News Candidates")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminPulseCandidateController {

    private final PulseCandidateService candidateService;

    @GetMapping
    @Operation(summary = "List candidates with optional status (default PENDING_REVIEW), source, and category filters")
    public ResponseEntity<ApiResponse<Page<PulseCandidateResponse>>> listCandidates(
            @RequestParam(required = false, defaultValue = "PENDING_REVIEW") PublicationStatus status,
            @RequestParam(required = false) Long sourceId,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<PulseCandidateResponse> candidates = candidateService.getCandidates(
                status, sourceId, category, PageRequest.of(safePage, safeSize, Sort.by("createdAt").descending()));

        return ResponseEntity.ok(ApiResponse.success("Pulse candidates retrieved successfully", candidates));
    }

    @GetMapping("/counts")
    @Operation(summary = "Get candidate counts broken down by category")
    public ResponseEntity<ApiResponse<java.util.Map<String, Long>>> getCandidateCategoryCounts(
            @RequestParam(required = false, defaultValue = "PENDING_REVIEW") PublicationStatus status,
            @RequestParam(required = false) Long sourceId) {

        java.util.Map<String, Long> counts = candidateService.getCandidateCategoryCounts(status, sourceId);
        return ResponseEntity.ok(ApiResponse.success("Category counts retrieved successfully", counts));
    }

    @GetMapping("/{id}")
    @Operation(summary = "View candidate details by ID")
    public ResponseEntity<ApiResponse<PulseCandidateResponse>> getCandidateById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Pulse candidate details retrieved", candidateService.getCandidateById(id)));
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve candidate into a Pulse item with optional editorial overrides")
    public ResponseEntity<ApiResponse<PulseItemResponse>> approveCandidate(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ApproveCandidateRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseItemResponse approvedItem = candidateService.approveCandidate(id, request, adminEmail);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Candidate successfully approved into Pulse item", approvedItem));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject candidate with reason")
    public ResponseEntity<ApiResponse<Void>> rejectCandidate(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody RejectCandidateRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        candidateService.rejectCandidate(id, request, adminEmail);
        return ResponseEntity.ok(ApiResponse.success("Candidate rejected successfully"));
    }
}
