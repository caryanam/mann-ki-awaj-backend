package com.mka.service.impl;

import com.mka.dto.request.*;
import com.mka.dto.response.PulseAuditLogResponse;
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
import com.mka.service.PulseItemAdminService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PulseItemAdminServiceImpl implements PulseItemAdminService {

    private final PulseItemRepository itemRepository;
    private final PulseCandidateRepository candidateRepository;
    private final PulseAuditLogRepository auditLogRepository;
    private final com.mka.repository.PostRepository postRepository;
    private final com.mka.repository.CommentRepository commentRepository;
    private final com.mka.repository.CommentLikeRepository commentLikeRepository;
    private final com.mka.repository.CommentReactionRepository commentReactionRepository;
    private final com.mka.repository.PulseReactionRepository pulseReactionRepository;

    @Override
    @Transactional(readOnly = true)
    public Page<PulseItemResponse> getAdminPulseItems(
            PublicationStatus status, PulsePlacement placement, ModerationStatus modStatus, String topic, Pageable pageable) {
        Page<PulseItem> page = itemRepository.findAdminItems(status, placement, modStatus, topic, pageable);
        return page.map(this::mapToResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public PulseItemResponse getAdminPulseItemById(Long id) {
        PulseItem item = itemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found with id: " + id));
        return mapToResponse(item);
    }

    @Override
    @Transactional
    public PulseItemResponse createPulseItem(CreatePulseItemRequest request, String adminEmail) {
        PulseCandidate candidate = null;
        if (request.getCandidateId() != null) {
            candidate = candidateRepository.findById(request.getCandidateId())
                    .orElseThrow(() -> new ResourceNotFoundException("Candidate not found with id: " + request.getCandidateId()));
            if (itemRepository.existsByCandidateId(candidate.getId())) {
                throw new BadRequestException("Pulse item already exists for candidate id: " + request.getCandidateId());
            }
            candidate.setStatus(PublicationStatus.APPROVED);
            candidateRepository.save(candidate);
        }

        PublicationStatus pubStatus = request.getPublicationStatus() != null
                ? request.getPublicationStatus()
                : PublicationStatus.PUBLISHED;

        Instant publishedAt = request.getPublishedAt();
        if (pubStatus == PublicationStatus.SCHEDULED) {
            if (publishedAt == null) {
                throw new BadRequestException("Scheduled items require a publishedAt timestamp");
            }
        } else if (publishedAt == null) {
            publishedAt = Instant.now();
        }

        PulseItem item = PulseItem.builder()
                .candidate(candidate)
                .title(request.getTitle().trim())
                .summary(request.getSummary())
                .content(request.getContent())
                .sourceName(request.getSourceName())
                .sourceUrl(request.getSourceUrl())
                .imageUrl(request.getImageUrl())
                .topic(request.getTopic().trim().toUpperCase())
                .subtopic(request.getSubtopic())
                .publicationStatus(pubStatus)
                .placement(request.getPlacement() != null ? request.getPlacement() : PulsePlacement.FEATURED_PULSE)
                .moderationStatus(request.getModerationStatus() != null ? request.getModerationStatus() : ModerationStatus.VISIBLE)
                .featuredPriority(request.getFeaturedPriority() != null ? request.getFeaturedPriority() : 0)
                .publishedAt(publishedAt)
                .promotionEndTime(request.getPromotionEndTime())
                .likeCount(0L)
                .commentCount(0L)
                .takeCount(0L)
                .build();

        PulseItem saved = itemRepository.save(item);

        auditLogRepository.save(PulseAuditLog.builder()
                .pulseItem(saved)
                .adminEmail(adminEmail)
                .action("CREATE_PULSE_ITEM")
                .details("Created PulseItem ID: " + saved.getId() + ", Title: " + saved.getTitle() + ", Status: " + saved.getPublicationStatus())
                .build());

        log.info("Pulse item created: id={}, by={}", saved.getId(), adminEmail);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public PulseItemResponse updatePulseItem(Long id, UpdatePulseItemRequest request, String adminEmail) {
        PulseItem item = itemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found with id: " + id));

        if (request.getTitle() != null && !request.getTitle().isBlank()) {
            item.setTitle(request.getTitle().trim());
        }
        if (request.getSummary() != null) {
            item.setSummary(request.getSummary());
        }
        if (request.getContent() != null) {
            item.setContent(request.getContent());
        }
        if (request.getSourceName() != null) {
            item.setSourceName(request.getSourceName());
        }
        if (request.getSourceUrl() != null) {
            item.setSourceUrl(request.getSourceUrl());
        }
        if (request.getImageUrl() != null) {
            item.setImageUrl(request.getImageUrl());
        }
        if (request.getTopic() != null && !request.getTopic().isBlank()) {
            item.setTopic(request.getTopic().trim().toUpperCase());
        }
        if (request.getSubtopic() != null) {
            item.setSubtopic(request.getSubtopic());
        }

        PulseItem updated = itemRepository.save(item);

        auditLogRepository.save(PulseAuditLog.builder()
                .pulseItem(updated)
                .adminEmail(adminEmail)
                .action("UPDATE_PULSE_ITEM")
                .details("Updated content details for PulseItem ID: " + updated.getId())
                .build());

        log.info("Pulse item updated: id={}, by={}", updated.getId(), adminEmail);
        return mapToResponse(updated);
    }

    @Override
    @Transactional
    public PulseItemResponse updatePublicationStatus(Long id, UpdatePulseItemPublicationRequest request, String adminEmail) {
        PulseItem item = itemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found with id: " + id));

        PublicationStatus oldStatus = item.getPublicationStatus();
        PublicationStatus newStatus = request.getPublicationStatus();

        if (newStatus == PublicationStatus.SCHEDULED) {
            if (request.getPublishedAt() == null) {
                throw new BadRequestException("Scheduled publication requires publishedAt timestamp");
            }
            item.setPublishedAt(request.getPublishedAt());
        } else if (newStatus == PublicationStatus.PUBLISHED) {
            if (item.getPublishedAt() == null || oldStatus != PublicationStatus.PUBLISHED) {
                item.setPublishedAt(request.getPublishedAt() != null ? request.getPublishedAt() : Instant.now());
            }
        }

        item.setPublicationStatus(newStatus);
        PulseItem saved = itemRepository.save(item);

        auditLogRepository.save(PulseAuditLog.builder()
                .pulseItem(saved)
                .adminEmail(adminEmail)
                .action("UPDATE_PUBLICATION_STATUS")
                .details("Changed publicationStatus from " + oldStatus + " to " + newStatus + " for PulseItem ID: " + saved.getId())
                .build());

        log.info("Pulse item publication status updated: id={}, from={}, to={}, by={}", id, oldStatus, newStatus, adminEmail);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public PulseItemResponse updatePlacement(Long id, UpdatePulseItemPlacementRequest request, String adminEmail) {
        PulseItem item = itemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found with id: " + id));

        PulsePlacement oldPlacement = item.getPlacement();
        PulsePlacement newPlacement = request.getPlacement();

        item.setPlacement(newPlacement);
        if (request.getFeaturedPriority() != null) {
            item.setFeaturedPriority(request.getFeaturedPriority());
        }

        if (request.getPromotionEndTime() != null) {
            if (request.getPromotionEndTime().isBefore(Instant.now())) {
                throw new com.mka.exception.BadRequestException("Promotion end time cannot be in the past");
            }
            item.setPromotionEndTime(request.getPromotionEndTime());
        } else {
            // When promotionEndTime is null, or item transitions, prevent stale past promotionEndTime from triggering immediate scheduler expiry
            item.setPromotionEndTime(null);
        }

        PulseItem saved = itemRepository.save(item);

        auditLogRepository.save(PulseAuditLog.builder()
                .pulseItem(saved)
                .adminEmail(adminEmail)
                .action("UPDATE_PLACEMENT")
                .details("Changed placement from " + oldPlacement + " to " + newPlacement + ", priority: " + saved.getFeaturedPriority() + " for PulseItem ID: " + saved.getId())
                .build());

        log.info("Pulse item placement updated: id={}, from={}, to={}, by={}", id, oldPlacement, newPlacement, adminEmail);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public PulseItemResponse updateModerationStatus(Long id, UpdatePulseItemModerationRequest request, String adminEmail) {
        PulseItem item = itemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found with id: " + id));

        ModerationStatus oldStatus = item.getModerationStatus();
        ModerationStatus newStatus = request.getModerationStatus();

        item.setModerationStatus(newStatus);
        PulseItem saved = itemRepository.save(item);

        String reason = request.getReason() != null ? request.getReason().trim() : "None provided";

        auditLogRepository.save(PulseAuditLog.builder()
                .pulseItem(saved)
                .adminEmail(adminEmail)
                .action(newStatus == ModerationStatus.HIDDEN ? "HIDE_PULSE_ITEM" : "RESTORE_PULSE_ITEM")
                .details("Changed moderationStatus from " + oldStatus + " to " + newStatus + ". Reason: " + reason)
                .build());

        log.info("Pulse item moderation status updated: id={}, from={}, to={}, by={}", id, oldStatus, newStatus, adminEmail);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public void deletePulseItemPermanently(Long id, String adminEmail, String reason) {
        PulseItem item = itemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found with id: " + id));

        long commentCount = commentRepository.countByPulseItemId(id);
        long takeCount = postRepository.countByPulseItemId(id);
        long reactionCount = pulseReactionRepository.countByPulseItemId(id);

        String finalReason = (reason != null && !reason.isBlank()) ? reason.trim() : "None provided";

        // 1. Immutable terminal audit log entry (pulseItem left null so it permanently survives without FK cascade)
        PulseAuditLog auditLog = PulseAuditLog.builder()
                .adminEmail(adminEmail)
                .action("PERMANENT_DELETE")
                .details(String.format("Permanently deleted PulseItem #%d: '%s' (Topic: %s, PublishedAt: %s). Impact: %d comments, %d takes, %d reactions. Reason: %s",
                        item.getId(), item.getTitle(), item.getTopic(), item.getPublishedAt(),
                        commentCount, takeCount, reactionCount, finalReason))
                .build();
        auditLogRepository.save(auditLog);

        // 2. Safely decouple and preserve User Takes as standalone community posts
        postRepository.detachPulseItemFromPosts(id);

        // 3. Clean up discussion-specific comments, child replies, comment reactions and comment likes
        List<Long> commentIds = commentRepository.findIdsByPulseItemId(id);
        if (!commentIds.isEmpty()) {
            commentReactionRepository.deleteByCommentIdIn(commentIds);
            commentLikeRepository.deleteByCommentIdIn(commentIds);
            commentRepository.detachParentCommentForPulseItem(id);
            commentRepository.deleteByPulseItemId(id);
        }

        // 4. Delete pulse reactions on this item
        pulseReactionRepository.deleteByPulseItemId(id);

        // 5. Unlink candidate if present to preserve candidate record
        if (item.getCandidate() != null) {
            item.setCandidate(null);
            itemRepository.saveAndFlush(item);
        }

        // 6. Delete the PulseItem row
        itemRepository.delete(item);

        log.warn("PulseItem #{} ('{}') was permanently deleted by admin: {}", id, item.getTitle(), adminEmail);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PulseAuditLogResponse> getAuditLogs(Long pulseItemId) {
        // Confirm item exists
        if (!itemRepository.existsById(pulseItemId)) {
            throw new ResourceNotFoundException("Pulse item not found with id: " + pulseItemId);
        }

        List<PulseAuditLog> logs = auditLogRepository.findByPulseItemIdOrderByCreatedAtDesc(pulseItemId);
        return logs.stream().map(logEntry -> PulseAuditLogResponse.builder()
                .id(logEntry.getId())
                .pulseItemId(logEntry.getPulseItem() != null ? logEntry.getPulseItem().getId() : null)
                .adminEmail(logEntry.getAdminEmail())
                .action(logEntry.getAction())
                .details(logEntry.getDetails())
                .createdAt(logEntry.getCreatedAt())
                .build()).toList();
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
