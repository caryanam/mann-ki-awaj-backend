package com.mka.controller;

import com.mka.dto.request.CreatePulseSourceRequest;
import com.mka.dto.request.UpdatePulseSourceRequest;
import com.mka.dto.response.ApiResponse;
import com.mka.dto.response.PulseSourceResponse;
import com.mka.service.PulseSourceService;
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
@RequestMapping({"/api/admin/pulse/sources", "/api/v1/admin/pulse/sources"})
@Tag(name = "Admin Pulse Sources", description = "Admin Management for Pulse RSS and News Sources")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminPulseSourceController {

    private final PulseSourceService sourceService;
    private final com.mka.pulse.ingestion.PulseIngestionService ingestionService;

    @GetMapping
    @Operation(summary = "List all Pulse sources with optional active filter")
    public ResponseEntity<ApiResponse<Page<PulseSourceResponse>>> listSources(
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<PulseSourceResponse> sources = sourceService.getSources(
                isActive, PageRequest.of(safePage, safeSize, Sort.by("name").ascending()));

        return ResponseEntity.ok(ApiResponse.success("Pulse sources retrieved successfully", sources));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get single Pulse source details by ID")
    public ResponseEntity<ApiResponse<PulseSourceResponse>> getSourceById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Pulse source details retrieved", sourceService.getSourceById(id)));
    }

    @PostMapping
    @Operation(summary = "Create a new permitted RSS/news source")
    public ResponseEntity<ApiResponse<PulseSourceResponse>> createSource(
            Authentication authentication,
            @Valid @RequestBody CreatePulseSourceRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseSourceResponse created = sourceService.createSource(request, adminEmail);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Pulse source created successfully", created));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an existing Pulse source")
    public ResponseEntity<ApiResponse<PulseSourceResponse>> updateSource(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody UpdatePulseSourceRequest request) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseSourceResponse updated = sourceService.updateSource(id, request, adminEmail);
        return ResponseEntity.ok(ApiResponse.success("Pulse source updated successfully", updated));
    }

    @PatchMapping("/{id}/toggle-active")
    @Operation(summary = "Enable or disable a Pulse source")
    public ResponseEntity<ApiResponse<PulseSourceResponse>> toggleSourceActive(
            Authentication authentication,
            @PathVariable Long id) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseSourceResponse updated = sourceService.toggleSourceActive(id, adminEmail);
        return ResponseEntity.ok(ApiResponse.success("Pulse source active status updated", updated));
    }

    @PostMapping("/{id}/fetch")
    @Operation(summary = "Manually trigger RSS fetch for a registered Pulse source")
    public ResponseEntity<ApiResponse<com.mka.dto.response.PulseIngestionResultResponse>> fetchSource(
            Authentication authentication,
            @PathVariable Long id) {

        String adminEmail = AdminSecurityUtil.extractAdminEmail(authentication);
        PulseSourceResponse source = sourceService.getSourceById(id);
        com.mka.pulse.ingestion.PulseIngestionService.IngestionSummary summary = ingestionService.ingestSource(id, adminEmail);

        com.mka.dto.response.PulseIngestionResultResponse result = com.mka.dto.response.PulseIngestionResultResponse.builder()
                .sourceId(source.getId())
                .sourceName(source.getName())
                .sourcesProcessed(summary.sourcesProcessed())
                .candidatesImported(summary.candidatesImported())
                .duplicatesSkipped(summary.duplicatesSkipped())
                .errorCount(summary.errorCount())
                .build();

        return ResponseEntity.ok(ApiResponse.success(
                String.format("Ingestion completed for '%s': %d imported, %d skipped, %d errors",
                        source.getName(), summary.candidatesImported(), summary.duplicatesSkipped(), summary.errorCount()),
                result));
    }
}
