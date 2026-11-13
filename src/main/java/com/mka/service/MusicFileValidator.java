package com.mka.service;

import com.mka.config.MusicUploadProperties;
import com.mka.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;

@Slf4j
@Component
public class MusicFileValidator {
    private static final Set<String> ALLOWED_AUDIO_MIME_TYPES = Set.of(
            "audio/mpeg", "audio/mp3", "audio/m4a", "audio/x-m4a", "audio/mp4",
            "audio/aac", "audio/aacp", "audio/x-aac",
            "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave",
            "audio/flac", "audio/x-flac",
            "audio/ogg", "application/ogg", "audio/vorbis",
            "audio/opus", "audio/webm", "video/webm", "audio/weba"
    );
    private static final Set<String> ALLOWED_AUDIO_EXTENSIONS = Set.of(
            "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "webm", "weba"
    );
    private final MusicUploadProperties properties;
    private final boolean validateSilence;

    public MusicFileValidator(MusicUploadProperties properties) {
        this(properties, false);
    }

    @Autowired
    public MusicFileValidator(MusicUploadProperties properties,
                              @Value("${music.validate-silence:false}") boolean validateSilence) {
        this.properties = properties;
        this.validateSilence = validateSilence;
    }

    public ValidatedFile validateAudio(MultipartFile file) {
        requirePresent(file, "INVALID_AUDIO_FILE");
        if (file.getSize() > properties.getMaxAudioSize().toBytes()) {
            throw new BadRequestException("AUDIO_FILE_TOO_LARGE");
        }
        String extension = safeExtension(file.getOriginalFilename(), "INVALID_AUDIO_FILE");
        if (!ALLOWED_AUDIO_EXTENSIONS.contains(extension)) {
            throw new BadRequestException("UNSUPPORTED_AUDIO_FORMAT");
        }
        String declaredMime = normalizeMime(file.getContentType());
        if (!declaredMime.isEmpty() && !ALLOWED_AUDIO_MIME_TYPES.contains(declaredMime) && !declaredMime.startsWith("audio/")) {
            throw new BadRequestException("INVALID_AUDIO_FILE");
        }
        try (InputStream input = new BufferedInputStream(file.getInputStream())) {
            byte[] signature = input.readNBytes(8);
            boolean id3 = signature.length >= 3 && signature[0] == 'I' && signature[1] == 'D' && signature[2] == '3';
            boolean frame = signature.length >= 2
                    && (signature[0] & 0xFF) == 0xFF
                    && (signature[1] & 0xE0) == 0xE0;
            boolean m4aFtyp = signature.length >= 8
                    && signature[4] == 'f' && signature[5] == 't' && signature[6] == 'y' && signature[7] == 'p';
            boolean aacAdts = signature.length >= 2
                    && (signature[0] & 0xFF) == 0xFF
                    && (signature[1] & 0xF0) == 0xF0;
            boolean riffWav = signature.length >= 4
                    && signature[0] == 'R' && signature[1] == 'I' && signature[2] == 'F' && signature[3] == 'F';
            boolean flac = signature.length >= 4
                    && signature[0] == 'f' && signature[1] == 'L' && signature[2] == 'a' && signature[3] == 'C';
            boolean oggOpus = signature.length >= 4
                    && signature[0] == 'O' && signature[1] == 'g' && signature[2] == 'g' && signature[3] == 'S';
            boolean opusHead = signature.length >= 4
                    && signature[0] == 'O' && signature[1] == 'p' && signature[2] == 'u' && signature[3] == 's';
            boolean webm = signature.length >= 4
                    && (signature[0] & 0xFF) == 0x1A
                    && (signature[1] & 0xFF) == 0x45
                    && (signature[2] & 0xFF) == 0xDF
                    && (signature[3] & 0xFF) == 0xA3;

            if (!id3 && !frame && !m4aFtyp && !aacAdts && !riffWav && !flac && !oggOpus && !opusHead && !webm) {
                throw new BadRequestException("INVALID_AUDIO_FILE");
            }
        } catch (IOException ex) {
            throw new BadRequestException("INVALID_AUDIO_FILE");
        }
        String finalMime = switch (extension) {
            case "mp3" -> "audio/mpeg";
            case "m4a" -> "audio/m4a";
            case "aac" -> "audio/aac";
            case "wav" -> "audio/wav";
            case "flac" -> "audio/flac";
            case "ogg" -> "audio/ogg";
            case "opus" -> "audio/opus";
            case "webm", "weba" -> "audio/webm";
            default -> "audio/mpeg";
        };
        checkAudioSilence(file, extension);
        return new ValidatedFile(extension, finalMime, file.getSize());
    }

    private void checkAudioSilence(MultipartFile file, String extension) {
        Path tempFile = null;
        try {
            tempFile = Files.createTempFile("mka-validate-", "." + extension);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, tempFile, StandardCopyOption.REPLACE_EXISTING);
            }

            // Run ffmpeg volumedetect
            ProcessBuilder pb = new ProcessBuilder(
                    "ffmpeg", "-i", tempFile.toAbsolutePath().toString(),
                    "-af", "volumedetect", "-f", "null", "-"
            );
            pb.redirectErrorStream(true);
            Process process = pb.start();

            Double meanVolume = null;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.contains("mean_volume:")) {
                        // e.g. [Parsed_volumedetect_0 @ ...] mean_volume: -91.0 dB
                        String[] parts = line.split("mean_volume:");
                        if (parts.length > 1) {
                            String val = parts[1].replace("dB", "").trim();
                            try {
                                meanVolume = Double.parseDouble(val);
                            } catch (NumberFormatException ignored) {}
                        }
                    }
                }
            }
            process.waitFor();

            if (meanVolume != null) {
                if (meanVolume <= -70.0) {
                    if (validateSilence) {
                        log.error("Rejected silent audio upload for '{}': mean volume is {} dB", file.getOriginalFilename(), meanVolume);
                        throw new BadRequestException("SILENT_AUDIO_FILE");
                    } else {
                        log.warn("Uploaded audio file '{}' appears silent (mean volume {} dB)", file.getOriginalFilename(), meanVolume);
                    }
                }
            }
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            // ffmpeg not found or failed to spawn; log and do not break upload unless explicitly enforced
            log.debug("ffmpeg silence detection check skipped or unavailable: {}", e.getMessage());
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {}
            }
        }
    }

    public ValidatedFile validateCover(MultipartFile file) {
        requirePresent(file, "INVALID_COVER_FILE");
        if (file.getSize() > properties.getMaxCoverSize().toBytes()) {
            throw new BadRequestException("COVER_FILE_TOO_LARGE");
        }
        String extension = safeExtension(file.getOriginalFilename(), "INVALID_COVER_FILE");
        String mime;
        if (extension.equals("jpg") || extension.equals("jpeg")) mime = "image/jpeg";
        else if (extension.equals("png")) mime = "image/png";
        else throw new BadRequestException("INVALID_COVER_FILE");

        if (!mime.equals(normalizeMime(file.getContentType()))) {
            throw new BadRequestException("INVALID_COVER_FILE");
        }
        try (InputStream input = new BufferedInputStream(file.getInputStream())) {
            input.mark(16);
            byte[] signature = input.readNBytes(8);
            input.reset();
            boolean jpeg = mime.equals("image/jpeg") && signature.length >= 3
                    && (signature[0] & 0xFF) == 0xFF && (signature[1] & 0xFF) == 0xD8
                    && (signature[2] & 0xFF) == 0xFF;
            boolean png = mime.equals("image/png") && signature.length == 8
                    && (signature[0] & 0xFF) == 0x89 && signature[1] == 'P' && signature[2] == 'N'
                    && signature[3] == 'G' && signature[4] == 0x0D && signature[5] == 0x0A
                    && signature[6] == 0x1A && signature[7] == 0x0A;
            if ((!jpeg && !png) || ImageIO.read(input) == null) {
                throw new BadRequestException("INVALID_COVER_FILE");
            }
        } catch (IOException ex) {
            throw new BadRequestException("INVALID_COVER_FILE");
        }
        return new ValidatedFile(extension.equals("jpeg") ? "jpg" : extension, mime, file.getSize());
    }

    private void requirePresent(MultipartFile file, String code) {
        if (file == null || file.isEmpty()) throw new BadRequestException(code);
    }

    private String safeExtension(String filename, String code) {
        if (filename == null || filename.isBlank() || filename.contains("/") || filename.contains("\\")) {
            throw new BadRequestException(code);
        }
        int dot = filename.lastIndexOf('.');
        if (dot <= 0 || dot == filename.length() - 1) throw new BadRequestException(code);
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String normalizeMime(String mime) {
        if (mime == null) return "";
        int semicolon = mime.indexOf(';');
        return (semicolon >= 0 ? mime.substring(0, semicolon) : mime).trim().toLowerCase(Locale.ROOT);
    }

    public record ValidatedFile(String extension, String mimeType, long size) {}
}
