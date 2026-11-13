package com.mka.exception;

import com.mka.config.MusicStorageProperties;
import com.mka.controller.MusicMediaController;
import com.mka.service.impl.LocalMusicStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    @TempDir
    Path tempDir;

    private MockMvc mockMvc;
    private MockMvc mediaMockMvc;

    @RestController
    static class TestFaultController {
        @GetMapping("/test/response-status-not-found")
        public void throwResponseStatusNotFound() {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Media not found");
        }

        @GetMapping("/test/response-status-without-reason")
        public void throwResponseStatusWithoutReason() {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        @GetMapping("/test/resource-not-found")
        public void throwResourceNotFound() {
            throw new ResourceNotFoundException("MUSIC_COVER_NOT_FOUND");
        }

        @GetMapping("/test/music-storage-exception")
        public void throwMusicStorageException() {
            throw new MusicStorageException(new java.io.IOException("Underlying disk failure"));
        }

        @GetMapping("/test/unexpected-runtime-exception")
        public void throwUnexpectedRuntimeException() {
            throw new RuntimeException("Unexpected internal failure with /var/media/disk/file.mp3");
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        mockMvc = MockMvcBuilders.standaloneSetup(new TestFaultController())
                .setControllerAdvice(handler)
                .build();

        MusicStorageProperties properties = new MusicStorageProperties();
        properties.setRoot(tempDir.resolve("music").toString());
        LocalMusicStorageService storage = new LocalMusicStorageService(properties);
        storage.initialize();

        byte[] audio = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".getBytes(StandardCharsets.US_ASCII);
        Files.write(tempDir.resolve("music/audio/valid.mp3"), audio);
        Files.write(tempDir.resolve("music/covers/valid.png"), new byte[]{1, 2, 3, 4});

        mediaMockMvc = MockMvcBuilders.standaloneSetup(new MusicMediaController(storage))
                .setControllerAdvice(handler)
                .build();
    }

    @Test
    void missingAudioFileReturns404() throws Exception {
        mediaMockMvc.perform(get("/media/music/audio/missing.mp3"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Media not found"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void missingCoverFileReturns404() throws Exception {
        mediaMockMvc.perform(get("/media/music/covers/missing.png"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Media not found"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void existingAudioFileStillReturns200() throws Exception {
        MvcResult initial = mediaMockMvc.perform(get("/media/music/audio/valid.mp3"))
                .andExpect(request().asyncStarted())
                .andReturn();
        mediaMockMvc.perform(asyncDispatch(initial))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCEPT_RANGES, "bytes"))
                .andExpect(content().contentType("audio/mpeg"));
    }

    @Test
    void existingRangeRequestsStillReturn206() throws Exception {
        MvcResult initial = mediaMockMvc.perform(get("/media/music/audio/valid.mp3")
                        .header(HttpHeaders.RANGE, "bytes=0-9"))
                .andExpect(request().asyncStarted())
                .andReturn();
        mediaMockMvc.perform(asyncDispatch(initial))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.ACCEPT_RANGES, "bytes"))
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 0-9/36"))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, 10))
                .andExpect(content().contentType("audio/mpeg"));
    }

    @Test
    void unexpectedStorageFailuresStillReturn500() throws Exception {
        mockMvc.perform(get("/test/music-storage-exception"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("MUSIC_STORAGE_ERROR"))
                .andExpect(jsonPath("$.timestamp").exists());

        mockMvc.perform(get("/test/unexpected-runtime-exception"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred. Please try again later."))
                .andExpect(content().string(not(containsString("/var/media/disk/file.mp3"))))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void existingResourceNotFoundExceptionBehaviorRemainsUnchanged() throws Exception {
        mockMvc.perform(get("/test/resource-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("MUSIC_COVER_NOT_FOUND"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void responseStatusExceptionWithoutReasonUsesStatusPhrase() throws Exception {
        mockMvc.perform(get("/test/response-status-without-reason"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Not Found"))
                .andExpect(jsonPath("$.timestamp").exists());
    }
}
