package com.mka.service;

import com.mka.dto.response.PostResponse;
import com.mka.dto.response.PulseItemResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface PulseDiscoveryService {

    List<PulseItemResponse> getFeaturedPulseItems(int limit);

    Page<PulseItemResponse> getPublicPulseItems(String topic, Pageable pageable);

    PulseItemResponse getPublicPulseItemById(Long id);

    Page<PostResponse> getPulseTakes(String email, Long id, Pageable pageable);

    default Page<PostResponse> getPulseTakes(Long id, Pageable pageable) {
        return getPulseTakes(null, id, pageable);
    }

    PulseItemResponse reactToPulseItem(String email, Long id, com.mka.dto.request.ReactionRequest request);

    PulseItemResponse removeReaction(String email, Long id);

    PulseItemResponse toggleLike(String email, Long id);
}

