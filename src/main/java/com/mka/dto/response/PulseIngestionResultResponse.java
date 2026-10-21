package com.mka.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PulseIngestionResultResponse {

    private Long sourceId;
    private String sourceName;
    private int sourcesProcessed;
    private int candidatesImported;
    private int duplicatesSkipped;
    private int errorCount;
}
