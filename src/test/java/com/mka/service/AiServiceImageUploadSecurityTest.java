package com.mka.service;

import com.mka.client.openai.OpenAIClient;
import com.mka.entity.User;
import com.mka.exception.BadRequestException;
import com.mka.repository.BlockedContentRepository;
import com.mka.service.impl.AiServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class AiServiceImageUploadSecurityTest {

    @Mock
    private OpenAIClient openAIClient;

    @Mock
    private BlockedContentRepository blockedContentRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    @InjectMocks
    private AiServiceImpl aiService;

    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = User.builder().id(1L).email("user@example.com").build();
    }

    @Test
    void testUpload_SvgFile_ThrowsBadRequestException() {
        MockMultipartFile svgFile = new MockMultipartFile(
                "file", "malicious.svg", "image/svg+xml",
                "<svg><script>alert('xss')</script></svg>".getBytes(StandardCharsets.UTF_8)
        );

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                aiService.moderateAndSaveImage(svgFile, testUser));

        assertTrue(ex.getMessage().contains("SVG files are strictly prohibited"));
    }

    @Test
    void testUpload_DisguisedSvgInPng_ThrowsBadRequestException() {
        MockMultipartFile fakePng = new MockMultipartFile(
                "file", "avatar.png", "image/png",
                "<?xml version=\"1.0\"?><svg onload=\"alert(1)\"></svg>".getBytes(StandardCharsets.UTF_8)
        );

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                aiService.moderateAndSaveImage(fakePng, testUser));

        assertTrue(ex.getMessage().contains("SVG content detected") || ex.getMessage().contains("strictly prohibited"));
    }

    @Test
    void testUpload_NonWhitelistedExtension_ThrowsBadRequestException() {
        MockMultipartFile exeFile = new MockMultipartFile(
                "file", "script.exe", "application/octet-stream",
                new byte[]{0x4D, 0x5A, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00}
        );

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                aiService.moderateAndSaveImage(exeFile, testUser));

        assertTrue(ex.getMessage().contains("Only JPEG, PNG, WebP, and GIF image files are allowed"));
    }

    @Test
    void testUpload_InvalidMagicBytes_ThrowsBadRequestException() {
        // Renamed to .png but content is plain text
        MockMultipartFile fakeBytes = new MockMultipartFile(
                "file", "photo.png", "image/png",
                "This is not a real PNG image file header content".getBytes(StandardCharsets.UTF_8)
        );

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                aiService.moderateAndSaveImage(fakeBytes, testUser));

        assertTrue(ex.getMessage().contains("Invalid image file signature"));
    }
}
