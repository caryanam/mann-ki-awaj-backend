package com.mka.service;

import com.mka.dto.request.*;
import com.mka.dto.response.PulseAuditLogResponse;
import com.mka.dto.response.PulseItemResponse;
import com.mka.enums.ModerationStatus;
import com.mka.enums.PublicationStatus;
import com.mka.enums.PulsePlacement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface PulseItemAdminService {

    Page<PulseItemResponse> getAdminPulseItems(PublicationStatus status, PulsePlacement placement, ModerationStatus modStatus, String topic, Pageable pageable);

    PulseItemResponse getAdminPulseItemById(Long id);

    PulseItemResponse createPulseItem(CreatePulseItemRequest request, String adminEmail);

    PulseItemResponse updatePulseItem(Long id, UpdatePulseItemRequest request, String adminEmail);

    PulseItemResponse updatePublicationStatus(Long id, UpdatePulseItemPublicationRequest request, String adminEmail);

    PulseItemResponse updatePlacement(Long id, UpdatePulseItemPlacementRequest request, String adminEmail);

    PulseItemResponse updateModerationStatus(Long id, UpdatePulseItemModerationRequest request, String adminEmail);

    void deletePulseItemPermanently(Long id, String adminEmail, String reason);

    List<PulseAuditLogResponse> getAuditLogs(Long pulseItemId);
}
