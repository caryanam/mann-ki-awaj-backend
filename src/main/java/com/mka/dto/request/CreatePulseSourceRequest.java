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
public class CreatePulseSourceRequest {

    @NotBlank(message = "Source name is required")
    @Size(max = 100, message = "Source name cannot exceed 100 characters")
    private String name;

    @NotBlank(message = "Feed URL is required")
    @Size(max = 500, message = "Feed URL cannot exceed 500 characters")
    private String feedUrl;

    @Size(max = 500, message = "Site URL cannot exceed 500 characters")
    private String siteUrl;

    @Size(max = 50, message = "Category cannot exceed 50 characters")
    @Builder.Default
    private String category = "GENERAL_NEWS";

    @Builder.Default
    private Boolean isActive = true;
}
