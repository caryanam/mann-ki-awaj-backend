package com.mka.pulse.lifecycle;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "pulse.lifecycle.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class PulseLifecycleScheduler {

    private final PulseLifecycleService lifecycleService;

    @Scheduled(fixedDelayString = "${pulse.lifecycle.publication-interval-ms:60000}")
    public void schedulePublicationCheck() {
        try {
            int count = lifecycleService.processScheduledPublications();
            if (count > 0) {
                log.info("PulseLifecycleScheduler: published {} scheduled items", count);
            }
        } catch (Exception e) {
            log.error("Error running scheduled publication check: {}", e.getMessage(), e);
        }
    }

    @Scheduled(fixedDelayString = "${pulse.lifecycle.expiry-interval-ms:60000}")
    public void schedulePromotionExpiryCheck() {
        try {
            int count = lifecycleService.processExpiredPromotions();
            if (count > 0) {
                log.info("PulseLifecycleScheduler: expired {} featured promotions to NORMAL_FEED", count);
            }
        } catch (Exception e) {
            log.error("Error running promotion expiry check: {}", e.getMessage(), e);
        }
    }
}
