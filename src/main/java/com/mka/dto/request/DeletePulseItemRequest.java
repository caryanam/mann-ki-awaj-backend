package com.mka.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeletePulseItemRequest {

    @NotBlank(message = "Deletion reason is required")
    @Size(max = 500, message = "Deletion reason cannot exceed 500 characters")
    private String reason;
}
