package com.mka.service.security;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class RateLimitResult {
    private final boolean allowed;
    private final long remainingTokens;
    private final long retryAfterSeconds;
}
