package com.mka.dto.request;

import com.mka.enums.PulsePlacement;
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
public class UpdatePulseItemPlacementRequest {

    @NotNull(message = "Placement is required")
    private PulsePlacement placement;

    private Integer featuredPriority;

    private Instant promotionEndTime;
}
