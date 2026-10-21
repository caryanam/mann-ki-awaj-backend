package com.mka.pulse.ingestion;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "pulse.ingestion.scheduler.enabled", havingValue = "true", matchIfMissing = false)
public class PulseIngestionScheduler {

    private final PulseIngestionService ingestionService;
    private final AtomicBoolean isRunning = new AtomicBoolean(false);

    @Scheduled(cron = "${pulse.ingestion.cron:0 */30 * * * *}")
    public void scheduleIngestion() {
        if (!isRunning.compareAndSet(false, true)) {
            log.warn("Previous Pulse ingestion run is still in progress. Skipping trigger.");
            return;
        }

        try {
            log.info("PulseIngestionScheduler triggered by 30-minute interval.");
            ingestionService.ingestAllActiveSources();
        } catch (Exception e) {
            log.error("Error during scheduled Pulse ingestion: {}", e.getMessage(), e);
        } finally {
            isRunning.set(false);
        }
    }
}
