package com.mka.pulse.lifecycle;

import com.mka.entity.PulseAuditLog;
import com.mka.entity.PulseItem;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import com.mka.repository.PulseAuditLogRepository;
import com.mka.repository.PulseItemRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PulseLifecycleServiceImpl implements PulseLifecycleService {

    private static final String SYSTEM_SCHEDULER_PRINCIPAL = "system@pulse.scheduler";

    private final PulseItemRepository itemRepository;
    private final PulseAuditLogRepository auditLogRepository;

    @Override
    @Transactional
    public int processScheduledPublications() {
        Instant now = Instant.now();
        List<PulseItem> scheduledItems = itemRepository.findByPublicationStatusAndPublishedAtBefore(
                PublicationStatus.SCHEDULED, now);

        if (scheduledItems.isEmpty()) {
            return 0;
        }

        log.debug("Found {} scheduled Pulse items eligible for automated publication", scheduledItems.size());
        int publishedCount = 0;

        for (PulseItem item : scheduledItems) {
            try {
                // Atomic transition query prevents duplicate transitions during concurrent scheduler runs
                int updated = itemRepository.transitionPublicationStatus(
                        item.getId(), PublicationStatus.SCHEDULED, PublicationStatus.PUBLISHED);

                if (updated == 1) {
                    auditLogRepository.save(PulseAuditLog.builder()
                            .pulseItem(item)
                            .adminEmail(SYSTEM_SCHEDULER_PRINCIPAL)
                            .action("SCHEDULED_PUBLISH")
                            .details("Automated publication of scheduled PulseItem ID: " + item.getId() + " at " + now)
                            .build());

                    publishedCount++;
                    log.info("Automated publication succeeded for scheduled PulseItem ID: {}", item.getId());
                } else {
                    log.debug("PulseItem ID: {} was already published or altered concurrently", item.getId());
                }
            } catch (Exception e) {
                log.error("Failed to transition scheduled PulseItem ID {}: {}", item.getId(), e.getMessage());
            }
        }

        return publishedCount;
    }

    @Override
    @Transactional
    public int processExpiredPromotions() {
        Instant now = Instant.now();
        List<PulseItem> expiredFeatured = itemRepository.findByPlacementAndPromotionEndTimeBefore(
                PulsePlacement.FEATURED_PULSE, now);

        if (expiredFeatured.isEmpty()) {
            return 0;
        }

        log.debug("Found {} featured Pulse items with expired promotion end times", expiredFeatured.size());
        int expiredCount = 0;

        for (PulseItem item : expiredFeatured) {
            try {
                // Atomic placement transition query prevents duplicate updates during concurrent runs
                int updated = itemRepository.transitionPlacement(
                        item.getId(), PulsePlacement.FEATURED_PULSE, PulsePlacement.NORMAL_FEED);

                if (updated == 1) {
                    auditLogRepository.save(PulseAuditLog.builder()
                            .pulseItem(item)
                            .adminEmail(SYSTEM_SCHEDULER_PRINCIPAL)
                            .action("PROMOTION_EXPIRED")
                            .details("Promotion end time (" + item.getPromotionEndTime() + ") passed. Transitioned placement from FEATURED_PULSE to NORMAL_FEED for PulseItem ID: " + item.getId())
                            .build());

                    expiredCount++;
                    log.info("Promotion expired. PulseItem ID: {} moved to NORMAL_FEED", item.getId());
                } else {
                    log.debug("PulseItem ID: {} placement was already updated concurrently", item.getId());
                }
            } catch (Exception e) {
                log.error("Failed to expire promotion for PulseItem ID {}: {}", item.getId(), e.getMessage());
            }
        }

        return expiredCount;
    }

    @Override
    @Transactional
    public LifecycleSummary processAllLifecycleTransitions() {
        int published = processScheduledPublications();
        int expired = processExpiredPromotions();
        return new LifecycleSummary(published, expired);
    }
}
