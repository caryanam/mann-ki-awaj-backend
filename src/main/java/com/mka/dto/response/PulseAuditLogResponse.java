package com.mka.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PulseAuditLogResponse {

    private Long id;
    private Long pulseItemId;
    private String adminEmail;
    private String action;
    private String details;
    private Instant createdAt;
}
