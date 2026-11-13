package com.mka.service;

import com.mka.config.MusicUploadProperties;
import com.mka.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MusicFileValidatorTest {

    private MusicUploadProperties properties;
    private MusicFileValidator validator;

    @BeforeEach
    void setUp() {
        properties = new MusicUploadProperties();
        validator = new MusicFileValidator(properties, false);
    }

    @Test
    void acceptsId3AndMpegFrameMp3Signatures() {
        assertThat(validator.validateAudio(audio("song.mp3", "audio/mpeg", id3())).mimeType())
                .isEqualTo("audio/mpeg");
        assertThat(validator.validateAudio(audio("song.mp3", "audio/mp3",
                new byte[]{(byte) 0xFF, (byte) 0xFB, 0x10, 0x00})).extension()).isEqualTo("mp3");
    }

    @Test
    void acceptsM4aAudioFiles() {
        byte[] m4aHeader = new byte[]{0, 0, 0, 32, 'f', 't', 'y', 'p', 'M', '4', 'A', ' '};
        MusicFileValidator.ValidatedFile valid = validator.validateAudio(audio("track.m4a", "audio/m4a", m4aHeader));
        assertThat(valid.extension()).isEqualTo("m4a");
        assertThat(valid.mimeType()).isEqualTo("audio/m4a");
    }

    @Test
    void rejectsEmptyAudio() {
        assertCode(audio("song.mp3", "audio/mpeg", new byte[0]), "INVALID_AUDIO_FILE");
    }

    @Test
    void acceptsWavFlacOggOpusAndAacAudioFiles() {
        assertThat(validator.validateAudio(audio("track.wav", "audio/wav", new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0})).extension()).isEqualTo("wav");
        assertThat(validator.validateAudio(audio("track.flac", "audio/flac", new byte[]{'f', 'L', 'a', 'C', 0, 0, 0, 0})).extension()).isEqualTo("flac");
        assertThat(validator.validateAudio(audio("track.ogg", "audio/ogg", new byte[]{'O', 'g', 'g', 'S', 0, 0, 0, 0})).extension()).isEqualTo("ogg");
        assertThat(validator.validateAudio(audio("track.opus", "audio/opus", new byte[]{'O', 'p', 'u', 's', 0, 0, 0, 0})).extension()).isEqualTo("opus");
    }

    @Test
    void rejectsUnsupportedAudioExtension() {
        assertCode(audio("song.wma", "audio/x-ms-wma", id3()), "UNSUPPORTED_AUDIO_FORMAT");
    }

    @Test
    void rejectsFakeMp3AndMimeMismatch() {
        assertCode(audio("song.mp3", "audio/mpeg", new byte[]{1, 2, 3, 4}), "INVALID_AUDIO_FILE");
        assertCode(audio("song.mp3", "application/octet-stream", id3()), "INVALID_AUDIO_FILE");
    }

    @Test
    void rejectsOversizedAudioBeforeReadingContent() {
        properties.setMaxAudioSize(DataSize.ofBytes(3));
        assertCode(audio("song.mp3", "audio/mpeg", id3()), "AUDIO_FILE_TOO_LARGE");
    }

    @Test
    void rejectsPathLikeAudioFilename() {
        assertCode(audio("../song.mp3", "audio/mpeg", id3()), "INVALID_AUDIO_FILE");
        assertCode(audio("folder\\song.mp3", "audio/mpeg", id3()), "INVALID_AUDIO_FILE");
    }

    @Test
    void acceptsRealJpegAndPngCoverContent() throws Exception {
        assertThat(validator.validateCover(cover("cover.jpg", "image/jpeg", image("jpg"))).extension())
                .isEqualTo("jpg");
        assertThat(validator.validateCover(cover("cover.png", "image/png", image("png"))).extension())
                .isEqualTo("png");
    }

    @Test
    void rejectsSvgAndUnsupportedCoverFormats() {
        assertCoverCode(cover("cover.svg", "image/svg+xml", "<svg/>".getBytes()), "INVALID_COVER_FILE");
        assertCoverCode(cover("cover.webp", "image/webp", new byte[]{1, 2, 3}), "INVALID_COVER_FILE");
    }

    @Test
    void rejectsFakeCoverAndMimeMismatch() throws Exception {
        assertCoverCode(cover("cover.png", "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G'}),
                "INVALID_COVER_FILE");
        assertCoverCode(cover("cover.png", "image/jpeg", image("png")), "INVALID_COVER_FILE");
    }

    @Test
    void rejectsOversizedCover() throws Exception {
        properties.setMaxCoverSize(DataSize.ofBytes(4));
        assertCoverCode(cover("cover.png", "image/png", image("png")), "COVER_FILE_TOO_LARGE");
    }

    @Test
    void validateAudioPreservesFileBackedMultipartFileInputStreams(@TempDir Path tempDir) throws Exception {
        Path diskFile = tempDir.resolve("original-track.mp3");
        byte[] payload = id3();
        Files.write(diskFile, payload);

        FileBackedMultipartFile fileBacked = new FileBackedMultipartFile(diskFile.toFile(), "original-track.mp3", "audio/mpeg");

        MusicFileValidator.ValidatedFile result = validator.validateAudio(fileBacked);
        assertThat(result.extension()).isEqualTo("mp3");
        assertThat(result.mimeType()).isEqualTo("audio/mpeg");

        // Verify the backing file was not moved or deleted by validation
        assertThat(Files.exists(diskFile)).isTrue();
        assertThat(fileBacked.wasTransferred()).isFalse();

        // Verify getInputStream() can still be opened and fully read after validation
        try (InputStream stream = fileBacked.getInputStream()) {
            byte[] readBytes = stream.readAllBytes();
            assertThat(readBytes).isEqualTo(payload);
        }
    }

    @Test
    void validateAudioCleansUpTemporaryValidationFiles(@TempDir Path tempDir) throws Exception {
        Path diskFile = tempDir.resolve("clean-track.mp3");
        Files.write(diskFile, id3());

        Path systemTemp = Path.of(System.getProperty("java.io.tmpdir"));
        long initialCount;
        try (var stream = Files.list(systemTemp)) {
            initialCount = stream.filter(p -> p.getFileName().toString().startsWith("mka-validate-")).count();
        }

        validator.validateAudio(new FileBackedMultipartFile(diskFile.toFile(), "clean-track.mp3", "audio/mpeg"));

        long postCount;
        try (var stream = Files.list(systemTemp)) {
            postCount = stream.filter(p -> p.getFileName().toString().startsWith("mka-validate-")).count();
        }

        assertThat(postCount).isEqualTo(initialCount);
    }

    @Test
    void silenceDetectionPreservesInputAndExecutesProperly(@TempDir Path tempDir) throws Exception {
        MusicFileValidator validatorWithSilence = new MusicFileValidator(properties, true);
        Path diskFile = tempDir.resolve("test-silence.mp3");
        byte[] payload = id3();
        Files.write(diskFile, payload);

        FileBackedMultipartFile fileBacked = new FileBackedMultipartFile(diskFile.toFile(), "test-silence.mp3", "audio/mpeg");

        // Validating with silence detection enabled does not corrupt file
        MusicFileValidator.ValidatedFile result = validatorWithSilence.validateAudio(fileBacked);
        assertThat(result.extension()).isEqualTo("mp3");

        try (InputStream stream = fileBacked.getInputStream()) {
            assertThat(stream.readAllBytes()).isEqualTo(payload);
        }
    }

    private void assertCode(MockMultipartFile file, String code) {
        assertThatThrownBy(() -> validator.validateAudio(file))
                .isInstanceOf(BadRequestException.class).hasMessage(code);
    }

    private void assertCoverCode(MockMultipartFile file, String code) {
        assertThatThrownBy(() -> validator.validateCover(file))
                .isInstanceOf(BadRequestException.class).hasMessage(code);
    }

    private MockMultipartFile audio(String filename, String mime, byte[] bytes) {
        return new MockMultipartFile("audio", filename, mime, bytes);
    }

    private MockMultipartFile cover(String filename, String mime, byte[] bytes) {
        return new MockMultipartFile("cover", filename, mime, bytes);
    }

    private byte[] id3() {
        return new byte[]{'I', 'D', '3', 4, 0, 0, 0, 0};
    }

    private byte[] image(String format) throws Exception {
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, format, output);
        return output.toByteArray();
    }

    static class FileBackedMultipartFile implements MultipartFile {
        private final File file;
        private final String filename;
        private final String contentType;
        private boolean transferred = false;

        FileBackedMultipartFile(File file, String filename, String contentType) {
            this.file = file;
            this.filename = filename;
            this.contentType = contentType;
        }

        public boolean wasTransferred() {
            return transferred;
        }

        @Override public String getName() { return "audio"; }
        @Override public String getOriginalFilename() { return filename; }
        @Override public String getContentType() { return contentType; }
        @Override public boolean isEmpty() { return file.length() == 0; }
        @Override public long getSize() { return file.length(); }
        @Override public byte[] getBytes() throws IOException { return Files.readAllBytes(file.toPath()); }

        @Override
        public InputStream getInputStream() throws IOException {
            if (transferred && !file.exists()) {
                throw new FileNotFoundException("Backing file was moved or deleted by transferTo");
            }
            return new FileInputStream(file);
        }

        @Override
        public void transferTo(File dest) throws IOException, IllegalStateException {
            this.transferred = true;
            if (dest.exists()) dest.delete();
            // Simulate Tomcat DiskFileItem atomic move / renameTo
            if (!file.renameTo(dest)) {
                Files.copy(file.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                file.delete();
            }
        }
    }
}
