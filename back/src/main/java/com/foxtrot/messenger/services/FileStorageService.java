package com.foxtrot.messenger.services;

import com.foxtrot.messenger.logging.Activity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    // Расширение берём по РЕАЛЬНОМУ MIME-типу, который определяет браузер по содержимому файла,
    // а не по имени файла (его клиент подделывает как угодно).
    private static final Map<String, String> ALLOWED_IMAGE_TYPES = Map.of(
            "image/png", ".png",
            "image/jpeg", ".jpg",
            "image/webp", ".webp",
            "image/gif", ".gif"
    );

    private static final Map<String, String> ALLOWED_ATTACHMENT_TYPES = Map.of(
            "image/png", ".png",
            "image/jpeg", ".jpg",
            "image/webp", ".webp",
            "image/gif", ".gif",
            "video/mp4", ".mp4",
            "video/webm", ".webm",
            "video/quicktime", ".mov"
    );

    // Путь принимаем только в таком виде: никаких подкаталогов и "..", только наши UUID-имена.
    private static final Pattern ATTACHMENT_URL = Pattern.compile(
            "^/uploads/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg|webp|gif|mp4|webm|mov|vwebm|vogg|vmp4|enc)$");
    private static final Set<String> VIDEO_EXTENSIONS = Set.of("mp4", "webm", "mov");
    private static final Map<String, String> DOCUMENT_TYPES = Map.of(
            "application/pdf", ".pdf", "text/plain", ".txt",
            "application/zip", ".zip", "application/json", ".json",
            "application/msword", ".doc", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", ".docx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", ".xlsx",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation", ".pptx");

    private static final String UPLOADS_PREFIX = "/uploads/";

    public record StoredAttachment(String url, String type) {}

    private final Path uploadsDir;
    private final VoiceMessageStorage voices;
    // Видео крупнее этого порога перекодируется ffmpeg (см. compressVideo)
    private final long compressThresholdBytes;

    public FileStorageService(@Value("${app.uploads.dir:./uploads}") String uploadsDir,
                              @Value("${app.media.video-compress-threshold-mb:15}") long compressThresholdMb, VoiceMessageStorage voices) {
        this.voices = voices;
        this.uploadsDir = Path.of(uploadsDir).toAbsolutePath().normalize();
        this.compressThresholdBytes = compressThresholdMb * 1024 * 1024;
        try {
            Files.createDirectories(this.uploadsDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось создать директорию для загрузок: " + this.uploadsDir, e);
        }
    }

    /** Картинка для аватарки и фона. */
    public String store(MultipartFile file) {
        String contentType = file.getContentType();
        String extension = contentType == null ? null : ALLOWED_IMAGE_TYPES.get(contentType.toLowerCase());
        if (extension == null) {
            throw new IllegalArgumentException("Недопустимый формат файла - поддерживаются PNG, JPEG, WEBP, GIF");
        }
        return save(file, extension);
    }

    /** Вложение сообщения: фото или видео. Большие видео сжимаются. */
    public StoredAttachment storeAttachment(MultipartFile file) {
        String contentType = file.getContentType();
        String extension = contentType == null ? null : ALLOWED_ATTACHMENT_TYPES.get(contentType.toLowerCase());
        if (extension == null) {
            extension = contentType == null ? null : DOCUMENT_TYPES.get(contentType.toLowerCase());
            if (extension == null) throw new IllegalArgumentException("Формат файла не поддерживается");
            return new StoredAttachment(save(file, extension), "FILE");
        }
        if (contentType.toLowerCase().startsWith("video/")) {
            String url = file.getSize() > compressThresholdBytes
                    ? compressVideo(file, extension)
                    : save(file, extension);
            return new StoredAttachment(url, "VIDEO");
        }
        return new StoredAttachment(save(file, extension), "IMAGE");
    }

    public StoredAttachment storeEncrypted(MultipartFile file, String type) {
        if (!Set.of("IMAGE", "VIDEO", "AUDIO").contains(type) || file.getSize() < 16
                || !"application/octet-stream".equals(file.getContentType())) {
            throw new IllegalArgumentException("Некорректное зашифрованное вложение");
        }
        String name = UUID.randomUUID() + ".enc";
        try (var input = file.getInputStream()) {
            Files.copy(input, uploadsDir.resolve(name));
            return new StoredAttachment(UPLOADS_PREFIX + name, type);
        } catch (IOException e) {
            deleteAttachments(List.of(UPLOADS_PREFIX + name));
            throw new UncheckedIOException(e);
        }
    }

    public StoredAttachment storeVoice(jakarta.servlet.http.HttpServletRequest request) throws IOException {
        return voices.store(request.getInputStream(), request.getContentType());
    }

    /** Проверяет путь вложения из сообщения и возвращает его тип (IMAGE или VIDEO). */
    public String attachmentTypeOf(String url) {
        Matcher matcher = ATTACHMENT_URL.matcher(url);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Некорректный путь вложения");
        }
        if (VoiceMessageStorage.contentType(url) != null) return "AUDIO";
        return VIDEO_EXTENSIONS.contains(matcher.group(1)) ? "VIDEO" : "IMAGE";
    }

    /** Удаляет файлы вложений с диска. Пути, не похожие на наши, пропускаются. */
    public void deleteAttachments(Collection<String> urls) {
        for (String url : urls) {
            if (url == null || !ATTACHMENT_URL.matcher(url).matches()) continue;
            Path file = uploadsDir.resolve(url.substring(UPLOADS_PREFIX.length())).normalize();
            if (!file.startsWith(uploadsDir)) continue;
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                log.warn("Не удалось удалить файл вложения {}", file, e);
            }
        }
    }

    /** Copies an authorized message attachment so deletion of the source cannot break a forward. */
    public String copyAttachment(String url) {
        if (!ATTACHMENT_URL.matcher(url).matches()) throw new IllegalArgumentException("Недоступное вложение");
        String name = url.substring(UPLOADS_PREFIX.length());
        if (VoiceMessageStorage.contentType(name) != null) return voices.copy(name);
        Path source = uploadsDir.resolve(name).normalize();
        String extension = url.substring(url.lastIndexOf('.'));
        Path target = uploadsDir.resolve(UUID.randomUUID() + extension);
        try { Files.copy(source, target); }
        catch (IOException e) { throw new UncheckedIOException("Не удалось переслать вложение", e); }
        return UPLOADS_PREFIX + target.getFileName();
    }

    private String save(MultipartFile file, String extension) {
        String fileName = UUID.randomUUID() + extension;
        Path target = uploadsDir.resolve(fileName).normalize();

        if (!target.startsWith(uploadsDir)) {
            throw new IllegalArgumentException("Некорректное имя файла");
        }

        try {
            file.transferTo(target);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось сохранить файл", e);
        }

        return UPLOADS_PREFIX + fileName;
    }

    /**
     * Перекодирует видео в H.264 (mp4): ширина до 1280px, CRF 24 - заметная экономия места
     * без видимой потери качества. Если ffmpeg недоступен, упал или результат не меньше оригинала,
     * сохраняем оригинал как есть - отправка от этого не ломается.
     */
    private String compressVideo(MultipartFile file, String extension) {
        String id = UUID.randomUUID().toString();
        // Промежуточный файл с другим расширением - раздаваться по /uploads он не может
        Path source = uploadsDir.resolve(id + ".src");
        Path target = uploadsDir.resolve(id + ".mp4");
        try {
            file.transferTo(source);
            long before = Files.size(source);

            if (transcode(source, target) && Files.size(target) < before) {
                Activity.log("VIDEO_COMPRESSED", "from", before, "to", Files.size(target));
                return UPLOADS_PREFIX + target.getFileName();
            }

            Files.deleteIfExists(target);
            Path original = uploadsDir.resolve(id + extension);
            Files.move(source, original);
            return UPLOADS_PREFIX + original.getFileName();
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось сохранить видео", e);
        } finally {
            try {
                Files.deleteIfExists(source);
            } catch (IOException e) {
                log.warn("Не удалось удалить временный файл {}", source, e);
            }
        }
    }

    private boolean transcode(Path input, Path output) {
        List<String> command = List.of(
                "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
                "-i", input.toString(),
                "-vf", "scale='min(1280,iw)':-2",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "24",
                "-c:a", "aac", "-b:a", "128k",
                "-movflags", "+faststart",
                output.toString()
        );
        try {
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(10, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                log.warn("ffmpeg не уложился в 10 минут, оставляем оригинал");
                return false;
            }
            if (process.exitValue() != 0) {
                log.warn("ffmpeg завершился с кодом {}, оставляем оригинал", process.exitValue());
                return false;
            }
            return Files.exists(output);
        } catch (IOException e) {
            log.warn("ffmpeg не запустился ({}), видео отправляется без сжатия", e.getMessage());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
