package com.mka.controller;

import com.mka.dto.response.ApiResponse;
import com.mka.entity.User;
import com.mka.repository.UserRepository;
import com.mka.service.AiService;
import com.mka.util.MediaUrlUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.Principal;
import java.util.Map;

@RestController
@Tag(name = "File Upload", description = "Image Upload & Static Media File Serving Endpoint")
@RequiredArgsConstructor
@Slf4j
public class FileUploadController {

    private static final Path UPLOAD_ROOT = Paths.get("uploads").toAbsolutePath().normalize();

    private final AiService aiService;
    private final UserRepository userRepository;

    @PostMapping({"/api/upload", "/api/upload/image"})
    @Operation(summary = "Upload and moderate post image file before publication")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadImage(
            @RequestParam("file") MultipartFile file,
            Principal principal) {

        if (principal == null || principal.getName() == null) {
            throw new com.mka.exception.UnauthorizedException("Authentication required to upload media files");
        }

        User currentUser = userRepository.findByEmail(principal.getName()).orElseThrow(
                () -> new com.mka.exception.UnauthorizedException("Authenticated user not found"));

        String imageUrl = aiService.moderateAndSaveImage(file, currentUser);

        Map<String, String> data = Map.of("imageUrl", MediaUrlUtils.toCanonicalRelativeUrl(imageUrl));

        return ResponseEntity.ok(
                ApiResponse.<Map<String, String>>builder()
                        .success(true)
                        .message("Image successfully moderated and uploaded")
                        .data(data)
                        .build()
        );
    }

    private static final Map<String, String> UPLOAD_AUDIO_TYPES = Map.of(
            "mp3", "audio/mpeg",
            "m4a", "audio/mp4",
            "aac", "audio/aac",
            "wav", "audio/wav",
            "flac", "audio/flac",
            "ogg", "audio/ogg",
            "opus", "audio/opus",
            "webm", "audio/webm",
            "weba", "audio/webm"
    );

    @GetMapping("/uploads/{filename:.+}")
    @Operation(summary = "Stream or download uploaded media file")
    public ResponseEntity<?> getUploadedFile(
            @PathVariable String filename,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) {
        Path file = resolveSafeUploadPath(filename);
        if (file == null) {
            return ResponseEntity.badRequest()
                    .header(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                    .body("Invalid file name".getBytes(StandardCharsets.UTF_8));
        }

        String audioMime = getAudioMimeType(filename);

        if (audioMime != null) {
            if (!Files.exists(file) || !Files.isRegularFile(file)) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            }
            try {
                com.mka.service.MusicStorageService.StoredMusicResource media =
                        new com.mka.service.MusicStorageService.StoredMusicResource(
                                new org.springframework.core.io.FileSystemResource(file),
                                audioMime,
                                Files.size(file)
                        );
                return com.mka.service.MusicMediaResponseFactory.audio(
                        media,
                        rangeHeader,
                        org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(365)).cachePublic()
                );
            } catch (Exception ex) {
                log.error("Failed to stream audio file: {}", filename, ex);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
            }
        }

        if (!Files.exists(file) || !Files.isRegularFile(file)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        try {
            byte[] imageBytes = Files.readAllBytes(file);
            String contentType = Files.probeContentType(file);
            if (contentType == null) {
                if (filename.toLowerCase().endsWith(".png")) contentType = "image/png";
                else if (filename.toLowerCase().endsWith(".webp")) contentType = "image/webp";
                else if (filename.toLowerCase().endsWith(".gif")) contentType = "image/gif";
                else contentType = "image/jpeg";
            }

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, contentType)
                    .header("X-Content-Type-Options", "nosniff")
                    .body(imageBytes);

        } catch (Exception e) {
            log.error("Unexpected error reading uploaded file: {}", filename, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @SuppressWarnings("unchecked")
    public <T> ResponseEntity<T> getUploadedFile(String filename) {
        return (ResponseEntity<T>) getUploadedFile(filename, null);
    }

    private String getAudioMimeType(String filename) {
        if (filename == null) return null;
        int idx = filename.lastIndexOf('.');
        if (idx < 0) return null;
        String ext = filename.substring(idx + 1).toLowerCase();
        return UPLOAD_AUDIO_TYPES.get(ext);
    }

    private Path resolveSafeUploadPath(String filename) {
        if (filename == null || filename.isBlank()) {
            return null;
        }

        try {
            String decodedFilename = URLDecoder.decode(filename, StandardCharsets.UTF_8);
            Path requestedPath = Paths.get(decodedFilename);
            if (requestedPath.isAbsolute()) {
                return null;
            }

            Path resolvedPath = UPLOAD_ROOT.resolve(requestedPath).normalize();
            return resolvedPath.startsWith(UPLOAD_ROOT) ? resolvedPath : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
