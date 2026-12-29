package com.foxtrot.messenger.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FileStorageServiceTest {

    @TempDir
    Path uploadsDir;

    private FileStorageService service;

    @BeforeEach
    void setUp() {
        // порог 0 МБ - любое видео считаем "большим" и пробуем перекодировать
        service = new FileStorageService(uploadsDir.toString(), 0, new VoiceMessageStorage(uploadsDir.toString(), ""));
    }

    @Test
    void attachmentTypeOfRecognizesPhotoAndVideo() {
        String photo = "/uploads/3f2b1c4e-5d6a-4b7c-8d9e-0f1a2b3c4d5e.jpg";
        String video = "/uploads/3f2b1c4e-5d6a-4b7c-8d9e-0f1a2b3c4d5e.mp4";

        assertThat(service.attachmentTypeOf(photo)).isEqualTo("IMAGE");
        assertThat(service.attachmentTypeOf(video)).isEqualTo("VIDEO");
    }

    @Test
    void attachmentTypeOfRejectsPathTraversalAndForeignPaths() {
        assertThatThrownBy(() -> service.attachmentTypeOf("/uploads/../../etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.attachmentTypeOf("https://evil.example/x.jpg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.attachmentTypeOf("/uploads/not-a-uuid.jpg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.attachmentTypeOf("/uploads/3f2b1c4e-5d6a-4b7c-8d9e-0f1a2b3c4d5e.exe"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deleteAttachmentsRemovesOnlyValidUploadFiles() throws IOException {
        String name = "3f2b1c4e-5d6a-4b7c-8d9e-0f1a2b3c4d5e.jpg";
        Path file = Files.write(uploadsDir.resolve(name), new byte[]{1, 2, 3});
        Path outside = Files.write(uploadsDir.getParent().resolve("keep-" + name), new byte[]{1});

        service.deleteAttachments(List.of("/uploads/" + name, "/uploads/../keep-" + name, "https://evil.example/x.jpg"));

        assertThat(file).doesNotExist();
        assertThat(outside).exists();
        Files.deleteIfExists(outside);
    }

    @Test
    void largeVideoIsTranscodedToMp4AndStaysSmaller() throws Exception {
        assumeTrue(ffmpegAvailable(), "ffmpeg не установлен - пропускаем проверку перекодирования");

        Path raw = uploadsDir.getParent().resolve("raw-" + System.nanoTime() + ".mp4");
        Process gen = new ProcessBuilder("ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
                "-f", "lavfi", "-i", "testsrc=duration=2:size=1920x1080:rate=30",
                "-c:v", "libx264", "-preset", "ultrafast", "-crf", "0", raw.toString())
                .redirectErrorStream(true).start();
        assumeTrue(gen.waitFor() == 0, "не удалось сгенерировать тестовое видео");

        MockMultipartFile upload = new MockMultipartFile("file", "clip.mp4", "video/mp4", Files.readAllBytes(raw));
        FileStorageService.StoredAttachment stored = service.storeAttachment(upload);

        assertThat(stored.type()).isEqualTo("VIDEO");
        assertThat(stored.url()).endsWith(".mp4");
        Path result = uploadsDir.resolve(stored.url().substring("/uploads/".length()));
        assertThat(result).exists();
        assertThat(Files.size(result)).isLessThan(upload.getSize());
        // временный файл не должен остаться рядом
        try (var files = Files.list(uploadsDir)) {
            assertThat(files.anyMatch(p -> p.getFileName().toString().endsWith(".src"))).isFalse();
        }
        Files.deleteIfExists(raw);
    }

    private static boolean ffmpegAvailable() {
        try {
            return new ProcessBuilder("ffmpeg", "-version").redirectErrorStream(true).start().waitFor() == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }
}
