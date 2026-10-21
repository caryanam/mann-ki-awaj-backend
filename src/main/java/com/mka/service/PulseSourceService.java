package com.mka.service;

import com.mka.dto.request.CreatePulseSourceRequest;
import com.mka.dto.request.UpdatePulseSourceRequest;
import com.mka.dto.response.PulseSourceResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PulseSourceService {

    Page<PulseSourceResponse> getSources(Boolean isActive, Pageable pageable);

    PulseSourceResponse getSourceById(Long id);

    PulseSourceResponse createSource(CreatePulseSourceRequest request, String adminEmail);

    PulseSourceResponse updateSource(Long id, UpdatePulseSourceRequest request, String adminEmail);

    PulseSourceResponse toggleSourceActive(Long id, String adminEmail);
}
