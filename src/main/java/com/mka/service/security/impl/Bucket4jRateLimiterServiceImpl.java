package com.mka.service.security.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.mka.service.security.RateLimitResult;
import com.mka.service.security.RateLimiterService;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.Refill;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Service
public class Bucket4jRateLimiterServiceImpl implements RateLimiterService {

    private final Cache<String, Bucket> bucketCache = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterAccess(1, TimeUnit.HOURS)
            .build();

    @Override
    public RateLimitResult tryConsume(String key, int capacity, Duration refillDuration) {
        Bucket bucket = bucketCache.get(key, k -> createBucket(capacity, refillDuration));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return RateLimitResult.builder()
                    .allowed(true)
                    .remainingTokens(probe.getRemainingTokens())
                    .retryAfterSeconds(0)
                    .build();
        } else {
            long nanos = probe.getNanosToWaitForRefill();
            long seconds = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(nanos));
            return RateLimitResult.builder()
                    .allowed(false)
                    .remainingTokens(0)
                    .retryAfterSeconds(seconds)
                    .build();
        }
    }

    private Bucket createBucket(int capacity, Duration refillDuration) {
        Refill refill = Refill.greedy(capacity, refillDuration);
        Bandwidth limit = Bandwidth.classic(capacity, refill);
        return Bucket.builder().addLimit(limit).build();
    }
}
