package com.mka.pulse.ingestion;

import com.mka.entity.PulseAuditLog;
import com.mka.entity.PulseCandidate;
import com.mka.entity.PulseSource;
import com.mka.enums.PublicationStatus;
import com.mka.exception.BadRequestException;
import com.mka.exception.ResourceNotFoundException;
import com.mka.repository.PulseAuditLogRepository;
import com.mka.repository.PulseCandidateRepository;
import com.mka.repository.PulseSourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class PulseIngestionServiceImpl implements PulseIngestionService {

    private final PulseSourceRepository sourceRepository;
    private final PulseCandidateRepository candidateRepository;
    private final PulseFeedFetcher feedFetcher;
    private final PulseFeedParser feedParser;
    private final PulseAuditLogRepository auditLogRepository;

    private final ConcurrentHashMap<Long, Boolean> activeIngestionLocks = new ConcurrentHashMap<>();

    @Override
    public IngestionSummary ingestAllActiveSources() {
        List<PulseSource> activeSources = sourceRepository.findByIsActiveTrue();
        log.info("Starting Pulse RSS/Atom ingestion for {} active sources", activeSources.size());

        int totalImported = 0;
        int totalSkipped = 0;
        int totalErrors = 0;

        for (PulseSource source : activeSources) {
            try {
                IngestionSummary summary = processSingleSource(source);
                totalImported += summary.candidatesImported();
                totalSkipped += summary.duplicatesSkipped();
                totalErrors += summary.errorCount();
            } catch (Exception e) {
                log.error("Unhandled error ingesting source id={}, name={}: {}", source.getId(), source.getName(), e.getMessage());
                totalErrors++;
            }
        }

        log.info("Completed Pulse ingestion cycle: sources={}, imported={}, duplicatesSkipped={}, errors={}",
                activeSources.size(), totalImported, totalSkipped, totalErrors);

        return new IngestionSummary(activeSources.size(), totalImported, totalSkipped, totalErrors);
    }

    @Override
    @Transactional
    public IngestionSummary ingestSource(Long sourceId) {
        return ingestSource(sourceId, "ADMIN_MANUAL");
    }

    @Override
    @Transactional
    public IngestionSummary ingestSource(Long sourceId, String adminEmail) {
        if (activeIngestionLocks.putIfAbsent(sourceId, Boolean.TRUE) != null) {
            throw new BadRequestException("Ingestion is already in progress for source ID " + sourceId + ". Please wait for it to complete.");
        }

        try {
            PulseSource source = sourceRepository.findById(sourceId)
                    .orElseThrow(() -> new ResourceNotFoundException("Pulse source not found with id: " + sourceId));

            IngestionSummary summary = processSingleSource(source);

            // Record audit log for traceability
            if (auditLogRepository != null && adminEmail != null && !adminEmail.isBlank()) {
                auditLogRepository.save(PulseAuditLog.builder()
                        .adminEmail(adminEmail)
                        .action("FETCH_SOURCE_MANUAL")
                        .details(String.format("Manual RSS fetch for source ID %d ('%s'): imported=%d, duplicatesSkipped=%d, errors=%d",
                                source.getId(), source.getName(), summary.candidatesImported(), summary.duplicatesSkipped(), summary.errorCount()))
                        .build());
            }

            return summary;
        } finally {
            activeIngestionLocks.remove(sourceId);
        }
    }

    private IngestionSummary processSingleSource(PulseSource source) {
        if (!Boolean.TRUE.equals(source.getIsActive())) {
            log.info("Skipping inactive source id={}, name={}", source.getId(), source.getName());
            return new IngestionSummary(1, 0, 0, 0);
        }

        int imported = 0;
        int skipped = 0;
        int errors = 0;

        try {
            log.debug("Fetching feed for source id={}, name={}, url={}", source.getId(), source.getName(), source.getFeedUrl());
            String xmlContent = feedFetcher.fetchFeedContent(source.getFeedUrl());
            List<ParsedPulseArticle> articles = feedParser.parse(xmlContent);

            for (ParsedPulseArticle article : articles) {
                try {
                    String hash = article.getSourceUrlHash();
                    if (candidateRepository.existsBySourceUrlHash(hash)) {
                        skipped++;
                        continue;
                    }

                    String assignedCategory = source.getCategory() != null && !source.getCategory().isBlank()
                            ? com.mka.enums.PulseCategory.fromString(source.getCategory()).name()
                            : com.mka.enums.PulseCategory.GENERAL_NEWS.name();

                    // Save as review-only candidate. Never publish automatically!
                    PulseCandidate candidate = PulseCandidate.builder()
                            .source(source)
                            .category(assignedCategory)
                            .title(article.getTitle())
                            .summary(article.getSummary())
                            .content(article.getContent())
                            .sourceUrl(article.getSourceUrl())
                            .sourceUrlHash(hash)
                            .imageUrl(article.getImageUrl())
                            .publishedAt(article.getPublishedAt())
                            .status(PublicationStatus.PENDING_REVIEW)
                            .build();

                    candidateRepository.save(candidate);
                    imported++;
                } catch (Exception e) {
                    log.warn("Error persisting candidate from source {}: {}", source.getName(), e.getMessage());
                    errors++;
                }
            }

            source.setLastFetchedAt(Instant.now());
            sourceRepository.save(source);
            log.info("Source '{}' processed: imported={}, duplicates={}, errors={}",
                    source.getName(), imported, skipped, errors);

        } catch (Exception e) {
            log.warn("Failed to process feed for source '{}': {}", source.getName(), e.getMessage());
            errors++;
        }

        return new IngestionSummary(1, imported, skipped, errors);
    }
}
