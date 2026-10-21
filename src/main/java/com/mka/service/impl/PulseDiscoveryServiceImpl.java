package com.mka.service.impl;

import com.mka.dto.response.PostResponse;
import com.mka.dto.response.PulseItemResponse;
import com.mka.entity.PulseItem;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.exception.ResourceNotFoundException;
import com.mka.repository.PulseItemRepository;
import com.mka.service.PostService;
import com.mka.service.PulseDiscoveryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PulseDiscoveryServiceImpl implements PulseDiscoveryService {

    private final PulseItemRepository itemRepository;
    private final PostService postService;
    private final com.mka.repository.PulseReactionRepository pulseReactionRepository;
    private final com.mka.repository.UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public List<PulseItemResponse> getFeaturedPulseItems(int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 20);
        Instant now = Instant.now();
        List<PulseItem> items = itemRepository.findActiveFeaturedItems(now, PageRequest.of(0, safeLimit));
        return items.stream().map(this::mapToPublicResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PulseItemResponse> getPublicPulseItems(String topic, Pageable pageable) {
        Instant now = Instant.now();
        Page<PulseItem> page;
        if (topic != null && !topic.trim().isEmpty() && !"ALL".equalsIgnoreCase(topic.trim())) {
            page = itemRepository.findActivePublicItemsByTopic(topic.trim(), now, pageable);
        } else {
            page = itemRepository.findActivePublicItems(now, pageable);
        }
        return page.map(this::mapToPublicResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public PulseItemResponse getPublicPulseItemById(Long id) {
        Instant now = Instant.now();
        PulseItem item = itemRepository.findByIdAndPublicationStatusAndModerationStatusAndPublishedAtBefore(
                        id, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE, now)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found or not currently available with id: " + id));

        return mapToPublicResponse(item);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PostResponse> getPulseTakes(String email, Long id, Pageable pageable) {
        // Enforce that pulse item exists, is PUBLISHED, is VISIBLE, and publishedAt <= now
        getPublicPulseItemById(id);

        return postService.getPostsByPulseItemId(email, id, pageable);
    }

    @Override
    @Transactional
    public PulseItemResponse reactToPulseItem(String email, Long id, com.mka.dto.request.ReactionRequest request) {
        com.mka.entity.User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Instant now = Instant.now();
        PulseItem item = itemRepository.findByIdAndPublicationStatusAndModerationStatusAndPublishedAtBefore(
                        id, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE, now)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found or not currently available with id: " + id));

        var existingOpt = pulseReactionRepository.findByPulseItemIdAndUserId(item.getId(), user.getId());
        if (existingOpt.isPresent()) {
            var existing = existingOpt.get();
            existing.setReactionType(request.getReactionType());
            pulseReactionRepository.save(existing);
        } else {
            pulseReactionRepository.save(com.mka.entity.PulseReaction.builder()
                    .pulseItem(item)
                    .user(user)
                    .reactionType(request.getReactionType())
                    .build());
            itemRepository.incrementLikeCount(item.getId());
            item.setLikeCount(item.getLikeCount() != null ? item.getLikeCount() + 1 : 1);
        }

        return mapToPublicResponse(item);
    }

    @Override
    @Transactional
    public PulseItemResponse removeReaction(String email, Long id) {
        com.mka.entity.User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Instant now = Instant.now();
        PulseItem item = itemRepository.findByIdAndPublicationStatusAndModerationStatusAndPublishedAtBefore(
                        id, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE, now)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found or not currently available with id: " + id));

        var existingOpt = pulseReactionRepository.findByPulseItemIdAndUserId(item.getId(), user.getId());
        if (existingOpt.isPresent()) {
            pulseReactionRepository.delete(existingOpt.get());
            itemRepository.decrementLikeCount(item.getId());
            item.setLikeCount(item.getLikeCount() != null && item.getLikeCount() > 0 ? item.getLikeCount() - 1 : 0);
        }

        return mapToPublicResponse(item);
    }

    @Override
    @Transactional
    public PulseItemResponse toggleLike(String email, Long id) {
        com.mka.entity.User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + email));

        Instant now = Instant.now();
        PulseItem item = itemRepository.findByIdAndPublicationStatusAndModerationStatusAndPublishedAtBefore(
                        id, PublicationStatus.PUBLISHED, ModerationStatus.VISIBLE, now)
                .orElseThrow(() -> new ResourceNotFoundException("Pulse item not found or not currently available with id: " + id));

        var existingOpt = pulseReactionRepository.findByPulseItemIdAndUserId(item.getId(), user.getId());
        if (existingOpt.isPresent()) {
            pulseReactionRepository.delete(existingOpt.get());
            itemRepository.decrementLikeCount(item.getId());
            item.setLikeCount(item.getLikeCount() != null && item.getLikeCount() > 0 ? item.getLikeCount() - 1 : 0);
        } else {
            pulseReactionRepository.save(com.mka.entity.PulseReaction.builder()
                    .pulseItem(item)
                    .user(user)
                    .reactionType(com.mka.enums.ReactionType.RELATE)
                    .build());
            itemRepository.incrementLikeCount(item.getId());
            item.setLikeCount(item.getLikeCount() != null ? item.getLikeCount() + 1 : 1);
        }

        return mapToPublicResponse(item);
    }

    private PulseItemResponse mapToPublicResponse(PulseItem item) {
        // Public response strictly omits internal editorial/audit statuses
        return PulseItemResponse.builder()
                .id(item.getId())
                .formattedId(item.getFormattedPulseId())
                .candidateId(null) // Do not expose internal candidate ID
                .title(item.getTitle())
                .summary(item.getSummary())
                .content(item.getContent())
                .sourceName(item.getSourceName())
                .sourceUrl(item.getSourceUrl())
                .imageUrl(item.getImageUrl())
                .topic(item.getTopic())
                .subtopic(item.getSubtopic())
                .placement(item.getPlacement())
                .publishedAt(item.getPublishedAt())
                .promotionEndTime(item.getPromotionEndTime())
                .likeCount(item.getLikeCount())
                .commentCount(item.getCommentCount())
                .takeCount(item.getTakeCount())
                .featuredPriority(item.getFeaturedPriority())
                .build();
    }
}
