package com.mka.service.impl;

import com.mka.client.openai.OpenAIClient;
import com.mka.dto.response.VoiceToTextResponse;
import com.mka.entity.BlockedContent;
import com.mka.entity.User;
import com.mka.exception.BadRequestException;
import com.mka.repository.BlockedContentRepository;
import com.mka.service.AiService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AiServiceImpl implements AiService {

    private static final Logger log = LoggerFactory.getLogger(AiServiceImpl.class);

    private final OpenAIClient openAIClient;
    private final BlockedContentRepository blockedContentRepository;
    private final PlatformTransactionManager transactionManager;

    @Value("${ai.moderation.enabled:true}")
    private boolean moderationEnabled;

    @Value("${ai.translation.enabled:true}")
    private boolean translationEnabled;

    private static final List<String> PROHIBITED_KEYWORDS = Arrays.asList(
            "fuck", "fucker", "fucking", "fucked", "motherfucker", "shit", "bullshit", "bitch", "bastard", "asshole",
            "cunt", "dick", "pussy", "slut", "whore", "nigger", "faggot", "retard",
            "kill", "bomb", "threat", "terror", "terrorist", "die", "death", "attack", "destroy", "shoot", "stab",
            "chutiya", "madarchod", "behenchod", "bhosdike", "gandu", "harami", "saala", "kamina", "lauda", "lode", "chut",
            "marun takel", "marun takin", "marun takne", "maar dunga", "maar denge"
    );

    @Override
    public void moderateContent(User user, String text, String contentType) {
        if (!moderationEnabled || text == null || text.trim().isEmpty()) {
            return;
        }

        String lowerText = text.toLowerCase(Locale.ROOT);
        String flaggedReason = null;

        // 1. Fast Path: Local Keyword & External URL/Link Check
        if (lowerText.matches(".*(https?://|www\\.|[a-z0-9-]+\\.(com|org|net|io|co|in|info|biz|me|app|dev|xyz|tech|online|store|site|link|top)).*")) {
            flaggedReason = "External links or web URLs are not permitted.";
            log.warn("Fast-path AI Moderation triggered for external link/URL");
        } else {
            for (String keyword : PROHIBITED_KEYWORDS) {
                if (lowerText.contains(keyword)) {
                    flaggedReason = "Abusive keyword or threat detected: " + keyword;
                    log.warn("Fast-path AI Moderation triggered for keyword: {}", keyword);
                    break;
                }
            }
        }

        // 2. AI Path: Multi-lingual AI Moderation via OpenAI LLM
        if (flaggedReason == null && openAIClient.isConfigured()) {
            try {
                String aiResult = openAIClient.moderateText(text);
                if (aiResult != null && aiResult.startsWith("UNSAFE")) {
                    flaggedReason = "AI Content Moderation flagged: " + aiResult.replace("UNSAFE:", "").trim();
                    log.warn("AI Multi-lingual Moderation flagged content for user {}: {}", user != null ? user.getEmail() : "anonymous", aiResult);
                }
            } catch (Exception e) {
                log.error("AI Text moderation call failed: {}. Continuing with safe path.", e.getMessage());
            }
        }

        if (flaggedReason != null) {
            saveBlockedAuditLog(user, contentType != null ? contentType : "POST", text, flaggedReason);
            throw new BadRequestException("Content blocked by AI moderation: " + flaggedReason);
        }
    }

    @Override
    public String moderateAndSaveImage(MultipartFile file, User user) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Uploaded image file is empty.");
        }

        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase().trim() : "";
        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "";
        String lowerName = originalName.toLowerCase();

        // 1. Strict SVG block
        if (contentType.contains("svg") || lowerName.endsWith(".svg")) {
            throw new BadRequestException("SVG files are strictly prohibited for security reasons.");
        }

        // 2. Strict Extension allowlist
        boolean validExt = lowerName.endsWith(".jpg")
                || lowerName.endsWith(".jpeg")
                || lowerName.endsWith(".png")
                || lowerName.endsWith(".webp")
                || lowerName.endsWith(".gif");
        if (!validExt) {
            throw new BadRequestException("Only JPEG, PNG, WebP, and GIF image files are allowed.");
        }

        // 3. Strict Content-Type allowlist (if provided)
        if (!contentType.isEmpty() && !contentType.equals("image/jpeg")
                && !contentType.equals("image/jpg")
                && !contentType.equals("image/png")
                && !contentType.equals("image/webp")
                && !contentType.equals("image/gif")) {
            throw new BadRequestException("Unsupported image content type: " + contentType);
        }

        if (file.getSize() > 10 * 1024 * 1024) {
            throw new BadRequestException("Image file size exceeds the 10MB limit.");
        }

        try {
            byte[] bytes = file.getBytes();
            if (bytes.length < 12) {
                throw new BadRequestException("Image file is corrupted or too small.");
            }

            // 4. Inspect content for SVG tags (prevent polyglot XML/SVG in renamed files)
            String headerText = new String(bytes, 0, Math.min(bytes.length, 512), java.nio.charset.StandardCharsets.UTF_8).toLowerCase();
            if (headerText.contains("<svg") || headerText.contains("<?xml") && headerText.contains("svg")) {
                throw new BadRequestException("SVG content detected. SVG files are strictly prohibited.");
            }

            // 5. Magic Bytes validation
            boolean isJpeg = (bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8 && bytes[2] == (byte) 0xFF);
            boolean isPng = (bytes[0] == (byte) 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47);
            boolean isGif = (bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == '8');
            boolean isWebp = (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P');

            if (!isJpeg && !isPng && !isGif && !isWebp) {
                throw new BadRequestException("Invalid image file signature. File does not match allowed image formats (JPEG, PNG, WebP, GIF).");
            }

            java.io.File uploadsDir = new java.io.File("uploads");
            if (!uploadsDir.exists()) {
                uploadsDir.mkdirs();
            }

            String ext = ".jpg";
            if (originalName != null && originalName.contains(".")) {
                ext = originalName.substring(originalName.lastIndexOf("."));
            }

            String fileName = UUID.randomUUID().toString() + ext;
            java.io.File destFile = new java.io.File(uploadsDir, fileName).getAbsoluteFile();

            try (java.io.InputStream is = file.getInputStream()) {
                java.nio.file.Files.copy(is, destFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            String moderationResult = openAIClient.moderateImage(bytes, contentType);

            if (moderationResult != null && moderationResult.startsWith("UNSAFE")) {
                log.warn("AI Image Moderation flagged image for user {}: {}", user != null ? user.getEmail() : "anonymous", moderationResult);
                String reason = moderationResult.replace("UNSAFE:", "").trim();
                
                try { destFile.delete(); } catch (Exception ignored) {}
                
                saveBlockedAuditLog(user, "POST_IMAGE", "/uploads/" + fileName, reason);
                throw new BadRequestException("Image content blocked by AI moderation: " + reason);
            }

            log.info("Successfully moderated and saved post image: /uploads/{}", fileName);
            return "/uploads/" + fileName;

        } catch (BadRequestException bre) {
            throw bre;
        } catch (Exception ex) {
            log.error("Failed to process image upload: {}", ex.getMessage(), ex);
            throw new BadRequestException("Could not upload and process image file: " + ex.getMessage());
        }
    }

    private void saveBlockedAuditLog(User user, String contentType, String content, String flaggedReason) {
        try {
            TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
            transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            transactionTemplate.executeWithoutResult(status -> {
                String handle = "anonymous";
                String email = "anonymous@mka.com";
                if (user != null) {
                    email = user.getEmail();
                    handle = "anonymous";
                }

                BlockedContent blocked = BlockedContent.builder()
                        .user(user)
                        .contentType(contentType)
                        .authorUsername(handle)
                        .authorEmail(email)
                        .originalContent(content)
                        .flaggedReason(flaggedReason)
                        .status("PENDING")
                        .blockedAt(Instant.now())
                        .build();

                blockedContentRepository.saveAndFlush(blocked);
                log.info("Successfully saved & committed AI blocked content footprint to DB in REQUIRES_NEW transaction for user: {}", email);
            });
        } catch (Exception e) {
            log.error("Failed to save blocked content log to database: {}", e.getMessage(), e);
        }
    }

    @Override
    public String translateText(String text, String sourceLanguage, String targetLanguage) {
        if (!translationEnabled || text == null || sourceLanguage == null || targetLanguage == null) {
            return text;
        }

        if (sourceLanguage.equalsIgnoreCase(targetLanguage)) {
            return text;
        }

        return text;
    }

    @Override
    public VoiceToTextResponse processVoiceToText(MultipartFile audioFile) {
        return processVoiceToText(audioFile, null);
    }

    @Override
    public VoiceToTextResponse processVoiceToText(MultipartFile audioFile, String language) {
        if (audioFile == null || audioFile.isEmpty()) {
            throw new BadRequestException("Audio file is required for speech-to-text processing.");
        }

        try {
            byte[] audioBytes = audioFile.getBytes();
            String fileName = audioFile.getOriginalFilename();
            if (fileName == null || fileName.trim().isEmpty()) {
                fileName = "voice_recording.webm";
            }
            return openAIClient.transcribeAudio(audioBytes, fileName, null, language);
        } catch (IOException e) {
            log.error("Failed to read audio file bytes for STT processing: {}", e.getMessage());
            throw new BadRequestException("Could not read uploaded audio file.");
        }
    }
}
