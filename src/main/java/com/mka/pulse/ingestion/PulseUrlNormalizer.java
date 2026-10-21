package com.mka.pulse.ingestion;

import com.mka.exception.BadRequestException;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public final class PulseUrlNormalizer {

    private static final Set<String> TRACKING_PARAMS = Set.of(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "gclid", "fbclid", "ref", "ocid", "ncid", "igshid", "mc_cid", "mc_eid"
    );

    private PulseUrlNormalizer() {
    }

    public static String normalizeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            throw new BadRequestException("Article URL cannot be empty");
        }

        String trimmed = rawUrl.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (Exception e) {
            throw new BadRequestException("Malformed article URL: " + rawUrl);
        }

        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase() : "https";
        String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
        int port = uri.getPort();

        String path = uri.getPath() != null ? uri.getPath() : "";
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }

        // Clean query parameters
        String query = uri.getQuery();
        String normalizedQuery = null;
        if (query != null && !query.isBlank()) {
            Map<String, String> params = new TreeMap<>();
            String[] pairs = query.split("&");
            for (String pair : pairs) {
                int idx = pair.indexOf("=");
                String key = idx > 0 ? pair.substring(0, idx) : pair;
                String value = idx > 0 && pair.length() > idx + 1 ? pair.substring(idx + 1) : "";
                String lowerKey = key.toLowerCase();
                if (!TRACKING_PARAMS.contains(lowerKey)) {
                    params.put(lowerKey, value);
                }
            }

            if (!params.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                boolean first = true;
                for (Map.Entry<String, String> entry : params.entrySet()) {
                    if (!first) sb.append("&");
                    sb.append(entry.getKey());
                    if (!entry.getValue().isEmpty()) {
                        sb.append("=").append(entry.getValue());
                    }
                    first = false;
                }
                normalizedQuery = sb.toString();
            }
        }

        StringBuilder urlBuilder = new StringBuilder();
        urlBuilder.append(scheme).append("://").append(host);
        if (port != -1 && (("http".equals(scheme) && port != 80) || ("https".equals(scheme) && port != 443))) {
            urlBuilder.append(":").append(port);
        }
        urlBuilder.append(path);
        if (normalizedQuery != null && !normalizedQuery.isEmpty()) {
            urlBuilder.append("?").append(normalizedQuery);
        }

        return urlBuilder.toString();
    }

    public static String calculateSha256Hash(String normalizedUrl) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(normalizedUrl.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hashBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available in environment", e);
        }
    }
}
