package com.mka.util;

import com.mka.exception.BadRequestException;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Set;

public final class UrlSecurityValidator {

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");
    private static final Set<String> BLOCKED_HOST_PATTERNS = Set.of(
            "localhost",
            "metadata.google.internal",
            "169.254.169.254"
    );

    private UrlSecurityValidator() {
    }

    public static String validateUrl(String urlString) {
        if (urlString == null || urlString.trim().isEmpty()) {
            throw new BadRequestException("URL cannot be empty");
        }

        String trimmed = urlString.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (Exception e) {
            throw new BadRequestException("Invalid URL syntax: " + e.getMessage());
        }

        String scheme = uri.getScheme();
        if (scheme == null || !ALLOWED_SCHEMES.contains(scheme.toLowerCase())) {
            throw new BadRequestException("URL scheme must be http or https");
        }

        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            throw new BadRequestException("URL host cannot be empty");
        }

        String lowerHost = host.toLowerCase().trim();
        if (BLOCKED_HOST_PATTERNS.contains(lowerHost)
                || lowerHost.endsWith(".localhost")
                || lowerHost.endsWith(".internal")
                || lowerHost.endsWith(".local")) {
            throw new BadRequestException("URL destination is an unsafe local/internal host: " + host);
        }

        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress address : addresses) {
                if (isUnsafeIpAddress(address)) {
                    throw new BadRequestException("URL resolves to an unsafe private or loopback IP: " + address.getHostAddress());
                }
            }
        } catch (UnknownHostException e) {
            // If DNS cannot resolve in offline test environments, verify it is not an IP address pattern
            if (lowerHost.matches("^\\d+\\.\\d+\\.\\d+\\.\\d+$") || lowerHost.contains(":")) {
                throw new BadRequestException("Invalid or unresolvable IP destination: " + host);
            }
        }

        return trimmed;
    }

    public static boolean isUnsafeIpAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }

        byte[] bytes = address.getAddress();
        if (bytes.length == 4) { // IPv4
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;

            // 10.0.0.0/8
            if (b0 == 10) return true;
            // 127.0.0.0/8
            if (b0 == 127) return true;
            // 172.16.0.0/12
            if (b0 == 172 && (b1 >= 16 && b1 <= 31)) return true;
            // 192.168.0.0/16
            if (b0 == 192 && b1 == 168) return true;
            // 169.254.0.0/16 (Link-local)
            if (b0 == 169 && b1 == 254) return true;
            // 100.64.0.0/10 (Carrier-grade NAT)
            if (b0 == 100 && (b1 >= 64 && b1 <= 127)) return true;
            // 0.0.0.0/8
            if (b0 == 0) return true;
        } else if (bytes.length == 16) { // IPv6
            int b0 = bytes[0] & 0xFF;

            // fc00::/7 (Unique Local Address, RFC 4193) -> covers fc00::/8 and fd00::/8
            if ((b0 & 0xFE) == 0xFC) {
                return true;
            }

            // ::ffff:0:0/96 (IPv4-mapped IPv6, RFC 4291)
            boolean isIpv4Mapped = true;
            for (int i = 0; i < 10; i++) {
                if (bytes[i] != 0) {
                    isIpv4Mapped = false;
                    break;
                }
            }
            if (isIpv4Mapped && (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF) {
                try {
                    byte[] v4Bytes = new byte[4];
                    System.arraycopy(bytes, 12, v4Bytes, 0, 4);
                    InetAddress v4Addr = InetAddress.getByAddress(v4Bytes);
                    return isUnsafeIpAddress(v4Addr);
                } catch (UnknownHostException ignored) {
                    return true;
                }
            }
        }

        return false;
    }
}
