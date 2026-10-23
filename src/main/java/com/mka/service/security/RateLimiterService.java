package com.mka.service.security;

import java.time.Duration;

public interface RateLimiterService {
    /**
     * Attempts to consume 1 token for the specified key within the given rate limit configuration.
     *
     * @param key unique identifier (e.g., client IP or username + route category)
     * @param capacity maximum tokens allowed in bucket
     * @param refillDuration duration over which bucket is refilled
     * @return RateLimitResult containing whether consumption succeeded, remaining tokens, and retry-after seconds
     */
    RateLimitResult tryConsume(String key, int capacity, Duration refillDuration);
}
