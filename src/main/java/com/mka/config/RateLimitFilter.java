package com.mka.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mka.service.security.ClientIpResolver;
import com.mka.service.security.RateLimitResult;
import com.mka.service.security.RateLimiterService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiterService rateLimiterService;
    private final ClientIpResolver clientIpResolver;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RateLimitFilter(
            @org.springframework.beans.factory.annotation.Autowired(required = false) RateLimiterService rateLimiterService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ClientIpResolver clientIpResolver) {
        this.rateLimiterService = rateLimiterService;
        this.clientIpResolver = clientIpResolver;
    }

    private static final List<String> ALLOWED_ORIGIN_PREFIXES = List.of(
            "https://awaazmanki.com",
            "https://www.awaazmanki.com",
            "https://api.awaazmanki.com",
            "http://localhost:",
            "http://127.0.0.1:"
    );

    private boolean isAllowedOrigin(String origin) {
        if (origin == null || origin.isBlank()) return false;
        String clean = origin.trim().toLowerCase(Locale.ROOT);
        if (clean.equals("http://localhost") || clean.equals("http://127.0.0.1")) return true;
        for (String prefix : ALLOWED_ORIGIN_PREFIXES) {
            if (clean.startsWith(prefix.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        String path = request.getRequestURI();
        if (path == null) {
            return false;
        }
        // Exclude static assets, uploads, documentation, actuator health
        return path.startsWith("/uploads/")
                || path.startsWith("/static/")
                || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        if (rateLimiterService == null || clientIpResolver == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        String method = request.getMethod();
        String clientIp = clientIpResolver.resolveClientIp(request);

        RateLimitResult result;

        if (path.equals("/api/auth/login")) {
            // Strict limit on Login: 5 per minute per IP
            result = rateLimiterService.tryConsume("login-ip:" + clientIp, 5, Duration.ofMinutes(1));
        } else if (path.startsWith("/api/auth/resend")) {
            // Strict limit on OTP resends: 3 per 5 minutes per IP
            result = rateLimiterService.tryConsume("otp-resend:" + clientIp, 3, Duration.ofMinutes(5));
        } else if (path.startsWith("/api/auth/register")) {
            // Registration: 5 per minute per IP
            result = rateLimiterService.tryConsume("register:" + clientIp, 5, Duration.ofMinutes(1));
        } else if (path.startsWith("/api/auth/verify") || path.startsWith("/api/auth/mobile/verify")) {
            // OTP verification: 10 per minute per IP
            result = rateLimiterService.tryConsume("otp-verify:" + clientIp, 10, Duration.ofMinutes(1));
        } else if (path.startsWith("/api/auth/forgot-password") || path.startsWith("/api/auth/reset-password")) {
            // Password reset: 5 per 15 minutes per IP
            result = rateLimiterService.tryConsume("password-reset:" + clientIp, 5, Duration.ofMinutes(15));
        } else if (path.startsWith("/api/auth/")) {
            // General auth: 10 per minute per IP
            result = rateLimiterService.tryConsume("auth:" + clientIp, 10, Duration.ofMinutes(1));
        } else if (("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method))
                && (path.startsWith("/api/posts") || path.startsWith("/api/comments") || path.startsWith("/api/topics"))) {
            // Content creation / mutation: 20 per minute per IP
            result = rateLimiterService.tryConsume("content-mutation:" + clientIp, 20, Duration.ofMinutes(1));
        } else if ("POST".equalsIgnoreCase(method) && path.startsWith("/api/upload")) {
            // File uploads: 10 per minute per IP
            result = rateLimiterService.tryConsume("uploads:" + clientIp, 10, Duration.ofMinutes(1));
        } else if (path.startsWith("/api/v1/translation") || path.startsWith("/api/translation")) {
            // Translation: 60 per minute per IP
            result = rateLimiterService.tryConsume("translation:" + clientIp, 60, Duration.ofMinutes(1));
        } else if (path.startsWith("/api/")) {
            // General API traffic: 300 per minute per IP
            result = rateLimiterService.tryConsume("general:" + clientIp, 300, Duration.ofMinutes(1));
        } else {
            result = RateLimitResult.builder().allowed(true).build();
        }

        if (!result.isAllowed()) {
            log.warn("Rate limit exceeded for IP {} on {} {}. Retry-After: {}s",
                    clientIp, method, path, result.getRetryAfterSeconds());

            response.setStatus(429);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Retry-After", String.valueOf(result.getRetryAfterSeconds()));

            String origin = request.getHeader("Origin");
            if (isAllowedOrigin(origin)) {
                response.setHeader("Access-Control-Allow-Origin", origin);
                response.setHeader("Access-Control-Allow-Credentials", "true");
                response.setHeader("Access-Control-Expose-Headers", "Retry-After");
            }

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("success", false);
            body.put("status", 429);
            body.put("message", "Too many requests. Please try again in " + result.getRetryAfterSeconds() + " seconds.");
            body.put("timestamp", LocalDateTime.now().toString());

            response.getWriter().write(objectMapper.writeValueAsString(body));
            response.getWriter().flush();
            return;
        }

        filterChain.doFilter(request, response);
    }
}
