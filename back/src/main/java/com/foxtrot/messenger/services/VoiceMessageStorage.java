package com.foxtrot.messenger.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

@Service
public class VoiceMessageStorage {
    private static final int MAX_BYTES = 3 * 1024 * 1024;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BYTES = 16;
    private static final byte VERSION = 1;

    private final Path directory;
    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public VoiceMessageStorage(@Value("${app.uploads.dir:./uploads}") String root,
                               @Value("${app.voice.storage-key:}") String configuredKey) {
        directory = Path.of(root).toAbsolutePath().normalize();
        if (configuredKey.isBlank()) {
            key = null;
        } else {
            byte[] decoded = Base64.getDecoder().decode(configuredKey.strip());
            if (decoded.length != 32) throw new IllegalArgumentException("VOICE_STORAGE_KEY must contain 32 base64-encoded bytes");
            key = new SecretKeySpec(decoded, "AES");
        }
    }

    public static String contentType(String name) {
        if (name.endsWith(".vwebm")) return "audio/webm";
        if (name.endsWith(".vogg")) return "audio/ogg";
        if (name.endsWith(".vmp4")) return "audio/mp4";
        return null;
    }

    public FileStorageService.StoredAttachment store(InputStream input, String contentType) throws IOException {
        requireKey();
        String mime = contentType == null ? "" : contentType.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        String extension = switch (mime) {
            case "audio/webm" -> ".vwebm";
            case "audio/ogg" -> ".vogg";
            case "audio/mp4" -> ".vmp4";
            default -> throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Формат записи не поддерживается");
        };
        byte[] audio = input.readNBytes(MAX_BYTES + 1);
        if (audio.length > MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Запись больше 3 МБ");
        if (audio.length == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Запись пуста");
        return new FileStorageService.StoredAttachment(write(audio, extension), "AUDIO");
    }

    public byte[] read(String name) {
        requireKey();
        Path file = directory.resolve(name);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] envelope = input.readNBytes(1 + NONCE_BYTES + MAX_BYTES + TAG_BYTES + 1);
            if (envelope.length <= 1 + NONCE_BYTES + TAG_BYTES || envelope.length > 1 + NONCE_BYTES + MAX_BYTES + TAG_BYTES || envelope[0] != VERSION) {
                throw new IOException("Invalid voice message container");
            }
            byte[] nonce = Arrays.copyOfRange(envelope, 1, 1 + NONCE_BYTES);
            return cipher(Cipher.DECRYPT_MODE, nonce, name).doFinal(envelope, 1 + NONCE_BYTES, envelope.length - 1 - NONCE_BYTES);
        } catch (IOException | GeneralSecurityException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Не удалось открыть голосовое сообщение", e);
        }
    }

    public String copy(String name) {
        return write(read(name), name.substring(name.lastIndexOf('.')));
    }

    private String write(byte[] audio, String extension) {
        String name = UUID.randomUUID() + extension;
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] ciphertext = cipher(Cipher.ENCRYPT_MODE, nonce, name).doFinal(audio);
            byte[] envelope = new byte[1 + NONCE_BYTES + ciphertext.length];
            envelope[0] = VERSION;
            System.arraycopy(nonce, 0, envelope, 1, NONCE_BYTES);
            System.arraycopy(ciphertext, 0, envelope, 1 + NONCE_BYTES, ciphertext.length);
            Files.write(directory.resolve(name), envelope, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return "/uploads/" + name;
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось сохранить голосовое сообщение", e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Не удалось зашифровать голосовое сообщение", e);
        }
    }

    private Cipher cipher(int mode, byte[] nonce, String name) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BYTES * Byte.SIZE, nonce));
        cipher.updateAAD(("foxtrot-voice-v1:" + name).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private void requireKey() {
        if (key == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Хранилище голосовых сообщений не настроено");
    }
}
