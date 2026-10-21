package com.mka.dto.request;

import com.mka.enums.PublicationStatus;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdatePulseItemPublicationRequest {

    @NotNull(message = "Publication status is required")
    private PublicationStatus publicationStatus;

    private Instant publishedAt;
}
