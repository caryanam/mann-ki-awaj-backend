package com.mka.service.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class ClientIpResolver {

    private final Set<String> trustedProxies;

    public ClientIpResolver(@Value("${app.rate-limiting.trusted-proxies:127.0.0.1,::1,0:0:0:0:0:0:0:1}") String proxies) {
        this.trustedProxies = Arrays.stream(proxies.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    public String resolveClientIp(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return "unknown";
        }
        String cleanRemote = remoteAddr.trim();

        // Only inspect forwarding headers if the immediate peer (remoteAddr) is in our trusted proxies list
        if (trustedProxies.contains(cleanRemote) || trustedProxies.contains("*")) {
            String forwardedFor = request.getHeader("X-Forwarded-For");
            if (forwardedFor != null && !forwardedFor.isBlank()) {
                String[] parts = forwardedFor.split(",");
                for (String part : parts) {
                    String candidate = part.trim();
                    if (!candidate.isBlank() && !"unknown".equalsIgnoreCase(candidate)) {
                        return candidate;
                    }
                }
            }
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && !realIp.isBlank() && !"unknown".equalsIgnoreCase(realIp.trim())) {
                return realIp.trim();
            }
        }

        return cleanRemote;
    }
}
