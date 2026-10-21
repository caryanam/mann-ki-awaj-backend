package com.mka.dto.request;

import com.mka.enums.ModerationStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdatePulseItemModerationRequest {

    @NotNull(message = "Moderation status is required")
    private ModerationStatus moderationStatus;

    @Size(max = 500, message = "Reason cannot exceed 500 characters")
    private String reason;
}
