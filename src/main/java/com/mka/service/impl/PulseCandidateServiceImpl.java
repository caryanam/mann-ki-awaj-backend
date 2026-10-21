package com.mka.service.impl;

import com.mka.dto.request.ApproveCandidateRequest;
import com.mka.dto.request.RejectCandidateRequest;
import com.mka.dto.response.PulseCandidateResponse;
import com.mka.dto.response.PulseItemResponse;
import com.mka.entity.PulseAuditLog;
import com.mka.entity.PulseCandidate;
import com.mka.entity.PulseItem;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import com.mka.exception.BadRequestException;
import com.mka.exception.ResourceNotFoundException;
import com.mka.repository.PulseAuditLogRepository;
import com.mka.repository.PulseCandidateRepository;
import com.mka.repository.PulseItemRepository;
import com.mka.service.PulseCandidateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class PulseCandidateServiceImpl implements PulseCandidateService {

    private final PulseCandidateRepository candidateRepository;
    private final PulseItemRepository itemRepository;
    private final PulseAuditLogRepository auditLogRepository;

    @Override
    @Transactional(readOnly = true)
    public Page<PulseCandidateResponse> getCandidates(PublicationStatus status, Long sourceId, String category, Pageable pageable) {
        String cleanCat = (category != null && !category.isBlank() && !category.equalsIgnoreCase("ALL"))
                ? com.mka.enums.PulseCategory.fromString(category).name()
                : null;
        Page<PulseCandidate> page = candidateRepository.findAdminCandidates(status, sourceId, cleanCat, pageable);
        return page.map(this::mapToResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PulseCandidateResponse> getCandidates(PublicationStatus status, Long sourceId, Pageable pageable) {
        return getCandidates(status, sourceId, null, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<String, Long> getCandidateCategoryCounts(PublicationStatus status, Long sourceId) {
        java.util.Map<String, Long> counts = new java.util.LinkedHashMap<>();
        counts.put("ALL", 0L);
        for (com.mka.enums.PulseCategory cat : com.mka.enums.PulseCategory.values()) {
            counts.put(cat.name(), 0L);
        }

        long total = candidateRepository.countAdminCandidates(status, sourceId);
        counts.put("ALL", total);

        java.util.List<Object[]> rows = candidateRepository.countCandidatesByCategory(status, sourceId);
        for (Object[] row : rows) {
            String rawCat = row[0] != null ? row[0].toString() : "GENERAL_NEWS";
            Long cnt = row[1] instanceof Number ? ((Number) row[1]).longValue() : 0L;
            String normalizedCat = com.mka.enums.PulseCategory.fromString(rawCat).name();
            counts.put(normalizedCat, counts.getOrDefault(normalizedCat, 0L) + cnt);
        }

        return counts;
    }

    @Override
    @Transactional(readOnly = true)
    public PulseCandidateResponse getCandidateById(Long id) {
        PulseCandidate candidate = candidateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate not found with id: " + id));
        return mapToResponse(candidate);
    }

    @Override
    @Transactional
    public PulseItemResponse approveCandidate(Long id, ApproveCandidateRequest request, String adminEmail) {
        PulseCandidate candidate = candidateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate not found with id: " + id));

        // Enforce duplicate approval prevention
        if (candidate.getStatus() == PublicationStatus.APPROVED || candidate.getStatus() == PublicationStatus.PUBLISHED) {
            throw new BadRequestException("Candidate ID " + id + " has already been approved");
        }
        if (itemRepository.existsByCandidateId(candidate.getId())) {
            throw new BadRequestException("A Pulse item already exists for candidate ID " + id);
        }

        // Update candidate status to APPROVED
        candidate.setStatus(PublicationStatus.APPROVED);
        candidateRepository.save(candidate);

        // Resolve attributes with optional editorial overrides
        String finalTitle = request != null && request.getTitle() != null && !request.getTitle().isBlank()
                ? request.getTitle().trim()
                : candidate.getTitle();

        String finalSummary = request != null && request.getSummary() != null
                ? request.getSummary()
                : candidate.getSummary();

        String finalContent = request != null && request.getContent() != null
                ? request.getContent()
                : candidate.getContent();

        String requestedCategory = null;
        if (request != null && request.getCategory() != null && !request.getCategory().isBlank()) {
            requestedCategory = request.getCategory().trim();
        } else if (request != null && request.getTopic() != null && !request.getTopic().isBlank()) {
            requestedCategory = request.getTopic().trim();
        }

        String finalTopic = requestedCategory != null
                ? com.mka.enums.PulseCategory.fromString(requestedCategory).name()
                : (candidate.getCategory() != null && !candidate.getCategory().isBlank()
                        ? com.mka.enums.PulseCategory.fromString(candidate.getCategory()).name()
                        : (candidate.getSource() != null && candidate.getSource().getCategory() != null
                                ? com.mka.enums.PulseCategory.fromString(candidate.getSource().getCategory()).name()
                                : com.mka.enums.PulseCategory.GENERAL_NEWS.name()));

        candidate.setCategory(finalTopic);

        String finalSubtopic = request != null ? request.getSubtopic() : null;

        String finalImageUrl = request != null && request.getImageUrl() != null
                ? request.getImageUrl()
                : candidate.getImageUrl();

        PublicationStatus finalPubStatus = request != null && request.getPublicationStatus() != null
                ? request.getPublicationStatus()
                : PublicationStatus.PUBLISHED;

        PulsePlacement finalPlacement = request != null && request.getPlacement() != null
                ? request.getPlacement()
                : PulsePlacement.FEATURED_PULSE;

        Integer finalPriority = request != null && request.getFeaturedPriority() != null
                ? request.getFeaturedPriority()
                : 0;

        Instant finalPublishedAt;
        if (finalPubStatus == PublicationStatus.SCHEDULED) {
            if (request == null || request.getScheduledTime() == null) {
                throw new BadRequestException("Scheduled publication requires scheduledTime");
            }
            finalPublishedAt = request.getScheduledTime();
        } else {
            finalPublishedAt = Instant.now();
        }

        Instant promotionEndTime = request != null ? request.getPromotionEndTime() : null;

        PulseItem item = PulseItem.builder()
                .candidate(candidate)
                .title(finalTitle)
                .summary(finalSummary)
                .content(finalContent)
                .sourceName(candidate.getSource() != null ? candidate.getSource().getName() : "Awaaj Pulse")
                .sourceUrl(candidate.getSourceUrl())
                .imageUrl(finalImageUrl)
                .topic(finalTopic)
                .subtopic(finalSubtopic)
                .publicationStatus(finalPubStatus)
                .placement(finalPlacement)
                .moderationStatus(ModerationStatus.VISIBLE)
                .featuredPriority(finalPriority)
                .publishedAt(finalPublishedAt)
                .promotionEndTime(promotionEndTime)
                .likeCount(0L)
                .commentCount(0L)
                .takeCount(0L)
                .build();

        PulseItem savedItem = itemRepository.save(item);

        auditLogRepository.save(PulseAuditLog.builder()
                .pulseItem(savedItem)
                .adminEmail(adminEmail)
                .action("APPROVE_CANDIDATE")
                .details("Approved candidate ID: " + candidate.getId() + " into PulseItem ID: " + savedItem.getId() + ", Title: " + savedItem.getTitle())
                .build());

        log.info("Candidate approved into PulseItem: candidateId={}, pulseItemId={}, by={}", id, savedItem.getId(), adminEmail);
        return mapToResponse(savedItem);
    }

    @Override
    @Transactional
    public void rejectCandidate(Long id, RejectCandidateRequest request, String adminEmail) {
        PulseCandidate candidate = candidateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate not found with id: " + id));

        if (candidate.getStatus() == PublicationStatus.APPROVED || candidate.getStatus() == PublicationStatus.PUBLISHED) {
            throw new BadRequestException("Cannot reject candidate ID " + id + " because it is already approved/published");
        }

        String reason = request != null && request.getReason() != null ? request.getReason().trim() : "Rejected by editor";
        candidate.setStatus(PublicationStatus.REJECTED);
        candidateRepository.save(candidate);

        auditLogRepository.save(PulseAuditLog.builder()
                .adminEmail(adminEmail)
                .action("REJECT_CANDIDATE")
                .details("Rejected candidate ID: " + candidate.getId() + ". Reason: " + reason)
                .build());

        log.info("Candidate rejected: candidateId={}, reason={}, by={}", id, reason, adminEmail);
    }

    private PulseCandidateResponse mapToResponse(PulseCandidate candidate) {
        String resolvedCategory = candidate.getCategory() != null && !candidate.getCategory().isBlank()
                ? com.mka.enums.PulseCategory.fromString(candidate.getCategory()).name()
                : (candidate.getSource() != null && candidate.getSource().getCategory() != null
                        ? com.mka.enums.PulseCategory.fromString(candidate.getSource().getCategory()).name()
                        : com.mka.enums.PulseCategory.GENERAL_NEWS.name());

        return PulseCandidateResponse.builder()
                .id(candidate.getId())
                .sourceId(candidate.getSource() != null ? candidate.getSource().getId() : null)
                .sourceName(candidate.getSource() != null ? candidate.getSource().getName() : null)
                .category(resolvedCategory)
                .title(candidate.getTitle())
                .summary(candidate.getSummary())
                .content(candidate.getContent())
                .sourceUrl(candidate.getSourceUrl())
                .imageUrl(candidate.getImageUrl())
                .publishedAt(candidate.getPublishedAt())
                .status(candidate.getStatus())
                .createdAt(candidate.getCreatedAt())
                .build();
    }

    private PulseItemResponse mapToResponse(PulseItem item) {
        return PulseItemResponse.builder()
                .id(item.getId())
                .formattedId(item.getFormattedPulseId())
                .candidateId(item.getCandidate() != null ? item.getCandidate().getId() : null)
                .title(item.getTitle())
                .summary(item.getSummary())
                .content(item.getContent())
                .sourceName(item.getSourceName())
                .sourceUrl(item.getSourceUrl())
                .imageUrl(item.getImageUrl())
                .topic(item.getTopic())
                .subtopic(item.getSubtopic())
                .placement(item.getPlacement())
                .publicationStatus(item.getPublicationStatus())
                .moderationStatus(item.getModerationStatus())
                .featuredPriority(item.getFeaturedPriority())
                .publishedAt(item.getPublishedAt())
                .promotionEndTime(item.getPromotionEndTime())
                .likeCount(item.getLikeCount())
                .commentCount(item.getCommentCount())
                .takeCount(item.getTakeCount())
                .createdAt(item.getCreatedAt())
                .updatedAt(item.getUpdatedAt())
                .build();
    }
}
