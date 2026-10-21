package com.mka.pulse.lifecycle;

public interface PulseLifecycleService {

    record LifecycleSummary(
            int scheduledPublished,
            int promotionsExpired
    ) {}

    int processScheduledPublications();

    int processExpiredPromotions();

    LifecycleSummary processAllLifecycleTransitions();
}
