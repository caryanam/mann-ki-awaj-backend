package com.mka.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Component
public final class MediaUrlUtils {

    private static String configuredBaseUrl = "";

    public MediaUrlUtils(@Value("${app.backend-base-url:}") String baseUrl) {
        setBaseUrl(baseUrl);
    }

    public static synchronized void setBaseUrl(String baseUrl) {
        if (baseUrl != null) {
            String trimmed = baseUrl.trim();
            if (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            configuredBaseUrl = trimmed;
        } else {
            configuredBaseUrl = "";
        }
    }

    public static String getBaseUrl() {
        if (configuredBaseUrl != null && !configuredBaseUrl.isEmpty()) {
            return configuredBaseUrl;
        }
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null && attributes.getRequest() != null) {
                return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    public static String toAbsoluteUrl(String path) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        String clean = path.trim();
        if (clean.startsWith("data:")) {
            return clean;
        }

        // If path already contains host with internal uploads or media, normalize it to relative
        if (clean.matches("(?i)^https?://[^/]+/(uploads|media|api/admin/music|api/music)/.*")) {
            clean = clean.replaceFirst("(?i)^https?://[^/]+", "");
        } else if (clean.startsWith("http://") || clean.startsWith("https://")) {
            return clean;
        }

        if (!clean.startsWith("/")) {
            clean = "/" + clean;
        }

        String base = getBaseUrl();
        if (base == null || base.isEmpty()) {
            return clean;
        }

        return base + clean;
    }

    public static String toCanonicalRelativeUrl(String path) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        String clean = path.trim();
        if (clean.matches("(?i)^https?://[^/]+/(uploads|media)/.*")) {
            clean = clean.replaceFirst("(?i)^https?://[^/]+", "");
        }
        return clean;
    }

    public static String validateAndCanonicalizeMediaUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return null;
        }
        String trimmed = rawUrl.trim();

        // 1. Check if this is an application upload path (relative or absolute referencing /uploads/)
        String uploadPath = null;
        if (trimmed.startsWith("/uploads/") || trimmed.startsWith("uploads/")) {
            uploadPath = trimmed.startsWith("/") ? trimmed : "/" + trimmed;
        } else if (trimmed.matches("(?i)^https?://[^/]+/uploads/.*")) {
            uploadPath = trimmed.replaceFirst("(?i)^https?://[^/]+", "");
        }

        if (uploadPath != null) {
            String filename = uploadPath.substring("/uploads/".length()).trim();
            // Validate filename against path traversal
            if (filename.isEmpty() || filename.contains("..") || filename.contains("/") || filename.contains("\\") || filename.contains("\0")) {
                throw new com.mka.exception.BadRequestException("Invalid media upload path: " + filename);
            }

            java.nio.file.Path uploadRoot = java.nio.file.Paths.get("uploads").toAbsolutePath().normalize();
            java.nio.file.Path targetFile = uploadRoot.resolve(filename).normalize();

            if (!targetFile.startsWith(uploadRoot) || !java.nio.file.Files.exists(targetFile) || !java.nio.file.Files.isRegularFile(targetFile)) {
                throw new com.mka.exception.BadRequestException("Referenced media file does not exist in uploads: " + filename);
            }

            return "/uploads/" + filename;
        }

        // 2. Otherwise, treat as external URL and enforce SSRF validation
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return UrlSecurityValidator.validateUrl(trimmed);
        }

        throw new com.mka.exception.BadRequestException("Invalid image URL format: must be an uploaded media file or a valid http/https URL.");
    }
}

