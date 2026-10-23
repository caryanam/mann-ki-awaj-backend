package com.mka.config;

import com.mka.service.security.RateLimitResult;
import com.mka.service.security.impl.Bucket4jRateLimiterServiceImpl;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterTest {

    @Test
    void testRateLimiter_AllowsWithinLimitAndBlocksWhenExceeded() {
        Bucket4jRateLimiterServiceImpl rateLimiter = new Bucket4jRateLimiterServiceImpl();

        // 3 tokens per 10 seconds
        RateLimitResult r1 = rateLimiter.tryConsume("test-ip-1", 3, Duration.ofSeconds(10));
        assertTrue(r1.isAllowed());
        assertEquals(2, r1.getRemainingTokens());

        RateLimitResult r2 = rateLimiter.tryConsume("test-ip-1", 3, Duration.ofSeconds(10));
        assertTrue(r2.isAllowed());
        assertEquals(1, r2.getRemainingTokens());

        RateLimitResult r3 = rateLimiter.tryConsume("test-ip-1", 3, Duration.ofSeconds(10));
        assertTrue(r3.isAllowed());
        assertEquals(0, r3.getRemainingTokens());

        // 4th should be blocked with Retry-After > 0
        RateLimitResult r4 = rateLimiter.tryConsume("test-ip-1", 3, Duration.ofSeconds(10));
        assertFalse(r4.isAllowed());
        assertTrue(r4.getRetryAfterSeconds() > 0);

        // Different key should not be blocked
        RateLimitResult other = rateLimiter.tryConsume("test-ip-2", 3, Duration.ofSeconds(10));
        assertTrue(other.isAllowed());
    }
}
