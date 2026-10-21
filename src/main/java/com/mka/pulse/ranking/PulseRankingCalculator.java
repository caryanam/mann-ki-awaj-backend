package com.mka.pulse.ranking;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
public class PulseRankingCalculator {

    private static final double LIKE_WEIGHT = 1.0;
    private static final double COMMENT_WEIGHT = 2.0;
    private static final double TAKE_WEIGHT = 3.0;
    private static final double PRIORITY_WEIGHT = 5.0;
    private static final double GRAVITY_POWER = 1.5;

    public double calculateHybridScore(PulseEngagementMetrics metrics, Instant evaluationTime) {
        if (metrics == null) {
            return 0.0;
        }

        long likes = metrics.getLikes() != null ? Math.max(0, metrics.getLikes()) : 0;
        long comments = metrics.getComments() != null ? Math.max(0, metrics.getComments()) : 0;
        long takes = metrics.getTakes() != null ? Math.max(0, metrics.getTakes()) : 0;
        int priority = metrics.getFeaturedPriority() != null ? Math.max(0, metrics.getFeaturedPriority()) : 0;

        double weightedEngagement = (likes * LIKE_WEIGHT)
                + (comments * COMMENT_WEIGHT)
                + (takes * TAKE_WEIGHT)
                + (priority * PRIORITY_WEIGHT);

        Instant publishedAt = metrics.getPublishedAt() != null ? metrics.getPublishedAt() : evaluationTime;
        long minutesAgo = Math.max(0, Duration.between(publishedAt, evaluationTime).toMinutes());
        double hoursAgo = minutesAgo / 60.0;

        double decayFactor = Math.pow(hoursAgo + 2.0, GRAVITY_POWER);

        return weightedEngagement / decayFactor;
    }
}
