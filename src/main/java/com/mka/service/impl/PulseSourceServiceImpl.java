package com.mka.service.impl;

import com.mka.dto.request.CreatePulseSourceRequest;
import com.mka.dto.request.UpdatePulseSourceRequest;
import com.mka.dto.response.PulseSourceResponse;
import com.mka.entity.PulseAuditLog;
import com.mka.entity.PulseSource;
import com.mka.enums.PulseCategory;
import com.mka.exception.BadRequestException;
import com.mka.exception.ResourceAlreadyExistsException;
import com.mka.exception.ResourceNotFoundException;
import com.mka.repository.PulseAuditLogRepository;
import com.mka.repository.PulseSourceRepository;
import com.mka.service.PulseSourceService;
import com.mka.util.UrlSecurityValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PulseSourceServiceImpl implements PulseSourceService {

    private final PulseSourceRepository sourceRepository;
    private final PulseAuditLogRepository auditLogRepository;

    @Override
    @Transactional(readOnly = true)
    public Page<PulseSourceResponse> getSources(Boolean isActive, Pageable pageable) {
        Page<PulseSource> page = isActive != null
                ? sourceRepository.findByIsActive(isActive, pageable)
                : sourceRepository.findAll(pageable);
        return page.map(this::mapToResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public PulseSourceResponse getSourceById(Long id) {
        PulseSource source = sourceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse source not found with id: " + id));
        return mapToResponse(source);
    }

    @Override
    @Transactional
    public PulseSourceResponse createSource(CreatePulseSourceRequest request, String adminEmail) {
        String safeFeedUrl = UrlSecurityValidator.validateUrl(request.getFeedUrl());
        if (sourceRepository.existsByFeedUrl(safeFeedUrl)) {
            throw new ResourceAlreadyExistsException("Pulse source with feed URL already exists: " + safeFeedUrl);
        }

        String safeSiteUrl = request.getSiteUrl();
        if (safeSiteUrl != null && !safeSiteUrl.trim().isEmpty()) {
            safeSiteUrl = UrlSecurityValidator.validateUrl(safeSiteUrl);
        }

        PulseSource source = PulseSource.builder()
                .name(request.getName().trim())
                .feedUrl(safeFeedUrl)
                .siteUrl(safeSiteUrl)
                .category(request.getCategory() != null && !request.getCategory().isBlank() ? request.getCategory().trim().toUpperCase() : "GENERAL_NEWS")
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                .build();

        PulseSource saved = sourceRepository.save(source);

        auditLogRepository.save(PulseAuditLog.builder()
                .adminEmail(adminEmail)
                .action("CREATE_SOURCE")
                .details("Created source ID: " + saved.getId() + ", Name: " + saved.getName() + ", FeedUrl: " + saved.getFeedUrl())
                .build());

        log.info("Pulse source created successfully: id={}, name={}, by={}", saved.getId(), saved.getName(), adminEmail);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public PulseSourceResponse updateSource(Long id, UpdatePulseSourceRequest request, String adminEmail) {
        PulseSource source = sourceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse source not found with id: " + id));

        String safeFeedUrl = UrlSecurityValidator.validateUrl(request.getFeedUrl());
        if (!safeFeedUrl.equalsIgnoreCase(source.getFeedUrl()) && sourceRepository.existsByFeedUrl(safeFeedUrl)) {
            throw new ResourceAlreadyExistsException("Another pulse source with feed URL already exists: " + safeFeedUrl);
        }

        String safeSiteUrl = request.getSiteUrl();
        if (safeSiteUrl != null && !safeSiteUrl.trim().isEmpty()) {
            safeSiteUrl = UrlSecurityValidator.validateUrl(safeSiteUrl);
        }

        source.setName(request.getName().trim());
        source.setFeedUrl(safeFeedUrl);
        source.setSiteUrl(safeSiteUrl);
        if (request.getCategory() != null) {
            source.setCategory(request.getCategory().trim().toUpperCase());
        }
        if (request.getIsActive() != null) {
            source.setIsActive(request.getIsActive());
        }

        PulseSource updated = sourceRepository.save(source);

        auditLogRepository.save(PulseAuditLog.builder()
                .adminEmail(adminEmail)
                .action("UPDATE_SOURCE")
                .details("Updated source ID: " + updated.getId() + ", Name: " + updated.getName())
                .build());

        log.info("Pulse source updated successfully: id={}, by={}", updated.getId(), adminEmail);
        return mapToResponse(updated);
    }

    @Override
    @Transactional
    public PulseSourceResponse toggleSourceActive(Long id, String adminEmail) {
        PulseSource source = sourceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse source not found with id: " + id));

        boolean newStatus = !Boolean.TRUE.equals(source.getIsActive());
        source.setIsActive(newStatus);
        PulseSource saved = sourceRepository.save(source);

        auditLogRepository.save(PulseAuditLog.builder()
                .adminEmail(adminEmail)
                .action("TOGGLE_SOURCE_ACTIVE")
                .details("Toggled source ID: " + saved.getId() + " active status to: " + newStatus)
                .build());

        log.info("Pulse source active status toggled: id={}, isActive={}, by={}", saved.getId(), newStatus, adminEmail);
        return mapToResponse(saved);
    }

    private PulseSourceResponse mapToResponse(PulseSource source) {
        return PulseSourceResponse.builder()
                .id(source.getId())
                .name(source.getName())
                .feedUrl(source.getFeedUrl())
                .siteUrl(source.getSiteUrl())
                .category(source.getCategory())
                .isActive(source.getIsActive())
                .lastFetchedAt(source.getLastFetchedAt())
                .createdAt(source.getCreatedAt())
                .updatedAt(source.getUpdatedAt())
                .build();
    }
}
