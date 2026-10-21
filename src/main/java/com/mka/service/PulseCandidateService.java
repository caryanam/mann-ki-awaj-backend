package com.mka.service;

import com.mka.dto.request.ApproveCandidateRequest;
import com.mka.dto.request.RejectCandidateRequest;
import com.mka.dto.response.PulseCandidateResponse;
import com.mka.dto.response.PulseItemResponse;
import com.mka.enums.PublicationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Map;

public interface PulseCandidateService {

    Page<PulseCandidateResponse> getCandidates(PublicationStatus status, Long sourceId, String category, Pageable pageable);

    default Page<PulseCandidateResponse> getCandidates(PublicationStatus status, Long sourceId, Pageable pageable) {
        return getCandidates(status, sourceId, null, pageable);
    }

    Map<String, Long> getCandidateCategoryCounts(PublicationStatus status, Long sourceId);

    PulseCandidateResponse getCandidateById(Long id);

    PulseItemResponse approveCandidate(Long id, ApproveCandidateRequest request, String adminEmail);

    void rejectCandidate(Long id, RejectCandidateRequest request, String adminEmail);
}
