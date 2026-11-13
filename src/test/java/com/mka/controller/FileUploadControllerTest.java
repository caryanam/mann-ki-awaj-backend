package com.mka.controller;

import com.mka.repository.UserRepository;
import com.mka.service.AiService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(MockitoExtension.class)
class FileUploadControllerTest {

    @Mock
    private AiService aiService;

    @Mock
    private UserRepository userRepository;

    private FileUploadController controller;
    private Path testFile;

    @BeforeEach
    void setUp() throws Exception {
        controller = new FileUploadController(aiService, userRepository);
        Path uploadRoot = Paths.get("uploads").toAbsolutePath().normalize();
        Files.createDirectories(uploadRoot);
        testFile = uploadRoot.resolve("path-security-test.png");
        Files.write(testFile, "valid-image-content".getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    void tearDown() throws Exception {
        Files.deleteIfExists(testFile);
    }

    @Test
    void getUploadedFile_ValidExistingFile() {
        ResponseEntity<byte[]> response = controller.getUploadedFile("path-security-test.png");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertArrayEquals("valid-image-content".getBytes(StandardCharsets.UTF_8), response.getBody());
        assertEquals("image/png", response.getHeaders().getFirst(HttpHeaders.CONTENT_TYPE));
        assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
    }

    @Test
    void uploadImage_WithoutPrincipal_ThrowsUnauthorizedException() {
        org.springframework.mock.web.MockMultipartFile file = new org.springframework.mock.web.MockMultipartFile(
                "file", "photo.png", "image/png", new byte[]{1, 2, 3});

        org.junit.jupiter.api.Assertions.assertThrows(
                com.mka.exception.UnauthorizedException.class,
                () -> controller.uploadImage(file, null)
        );
    }

    @Test
    void getUploadedFile_NonexistentImageReturns404() {
        ResponseEntity<?> response = controller.getUploadedFile("does-not-exist.png");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        org.junit.jupiter.api.Assertions.assertNull(response.getBody());
    }

    @Test
    void getUploadedFile_DirectoryReturns404() throws Exception {
        Path uploadRoot = Paths.get("uploads").toAbsolutePath().normalize();
        Path subDir = uploadRoot.resolve("sub-directory-test");
        Files.createDirectories(subDir);
        try {
            ResponseEntity<?> response = controller.getUploadedFile("sub-directory-test");
            assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        } finally {
            Files.deleteIfExists(subDir);
        }
    }

    @Test
    void getUploadedFile_FilesystemFailureReturns500() throws Exception {
        Path uploadRoot = Paths.get("uploads").toAbsolutePath().normalize();
        Path lockedFile = uploadRoot.resolve("locked-test.png");
        Files.write(lockedFile, "sample".getBytes(StandardCharsets.UTF_8));
        try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(
                lockedFile, java.nio.file.StandardOpenOption.WRITE);
             java.nio.channels.FileLock lock = channel.lock()) {
            ResponseEntity<?> response = controller.getUploadedFile("locked-test.png");
            assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        } finally {
            Files.deleteIfExists(lockedFile);
        }
    }

    @Test
    void getUploadedFile_NoResponseContainsModerationSvg() {
        ResponseEntity<?> missingImage = controller.getUploadedFile("does-not-exist.png");
        assertEquals(HttpStatus.NOT_FOUND, missingImage.getStatusCode());
        org.junit.jupiter.api.Assertions.assertNotEquals("image/svg+xml", missingImage.getHeaders().getFirst(HttpHeaders.CONTENT_TYPE));

        ResponseEntity<?> traversal = controller.getUploadedFile("../secret");
        assertEquals(HttpStatus.BAD_REQUEST, traversal.getStatusCode());
        if (traversal.getBody() instanceof byte[] b) {
            String bodyStr = new String(b, StandardCharsets.UTF_8);
            org.junit.jupiter.api.Assertions.assertFalse(bodyStr.contains("Flagged Media Footprint"));
            org.junit.jupiter.api.Assertions.assertFalse(bodyStr.contains("Media archived for admin audit"));
        }
    }

    @Test
    void getUploadedFile_RejectsParentTraversal() {
        assertEquals(HttpStatus.BAD_REQUEST, controller.getUploadedFile("../secret").getStatusCode());
    }

    @Test
    void getUploadedFile_RejectsMultipleTraversalLevels() {
        assertEquals(HttpStatus.BAD_REQUEST, controller.getUploadedFile("../../../../secret").getStatusCode());
    }

    @Test
    void getUploadedFile_RejectsAbsolutePath() {
        String absolutePath = Paths.get("secret.txt").toAbsolutePath().normalize().toString();

        assertEquals(HttpStatus.BAD_REQUEST, controller.getUploadedFile(absolutePath).getStatusCode());
    }

    @Test
    void getUploadedFile_RejectsEncodedTraversal() {
        assertEquals(HttpStatus.BAD_REQUEST, controller.getUploadedFile("%2e%2e%2fsecret").getStatusCode());
    }

    @Test
    void getUploadedFile_NonexistentAudioReturnsReal404() {
        ResponseEntity<?> response = controller.getUploadedFile("nonexistent.mp3");
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }

    @Test
    void getUploadedFile_AudioWithRangeReturns206() throws Exception {
        Path uploadRoot = Paths.get("uploads").toAbsolutePath().normalize();
        Path audioFile = uploadRoot.resolve("stream-test.mp3");
        byte[] bytes = new byte[100];
        for (int i = 0; i < 100; i++) bytes[i] = (byte) i;
        Files.write(audioFile, bytes);
        try {
            ResponseEntity<?> response = controller.getUploadedFile("stream-test.mp3", "bytes=0-9");
            assertEquals(HttpStatus.PARTIAL_CONTENT, response.getStatusCode());
            assertEquals("audio/mpeg", response.getHeaders().getFirst(org.springframework.http.HttpHeaders.CONTENT_TYPE));
            assertEquals("bytes 0-9/100", response.getHeaders().getFirst(org.springframework.http.HttpHeaders.CONTENT_RANGE));
            assertEquals("bytes", response.getHeaders().getFirst(org.springframework.http.HttpHeaders.ACCEPT_RANGES));
        } finally {
            Files.deleteIfExists(audioFile);
        }
    }

    @Test
    void getUploadedFile_WebmAudioReturnsAudioWebmMime() throws Exception {
        Path uploadRoot = Paths.get("uploads").toAbsolutePath().normalize();
        Path webmFile = uploadRoot.resolve("voice-note.webm");
        Files.write(webmFile, new byte[]{1, 2, 3, 4});
        try {
            ResponseEntity<?> response = controller.getUploadedFile("voice-note.webm", null);
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals("audio/webm", response.getHeaders().getFirst(org.springframework.http.HttpHeaders.CONTENT_TYPE));
            assertEquals("bytes", response.getHeaders().getFirst(org.springframework.http.HttpHeaders.ACCEPT_RANGES));
        } finally {
            Files.deleteIfExists(webmFile);
        }
    }

    @Test
    void getUploadedFile_InvalidRangeReturns416() throws Exception {
        Path uploadRoot = Paths.get("uploads").toAbsolutePath().normalize();
        Path audioFile = uploadRoot.resolve("invalid-range.mp3");
        Files.write(audioFile, new byte[50]);
        try {
            ResponseEntity<?> response = controller.getUploadedFile("invalid-range.mp3", "bytes=99999-");
            assertEquals(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE, response.getStatusCode());
        } finally {
            Files.deleteIfExists(audioFile);
        }
    }
}
