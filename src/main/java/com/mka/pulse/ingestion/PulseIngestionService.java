package com.mka.pulse.ingestion;

public interface PulseIngestionService {

    record IngestionSummary(
            int sourcesProcessed,
            int candidatesImported,
            int duplicatesSkipped,
            int errorCount
    ) {}

    IngestionSummary ingestAllActiveSources();

    IngestionSummary ingestSource(Long sourceId);

    IngestionSummary ingestSource(Long sourceId, String adminEmail);
}
