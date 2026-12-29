package com.foxtrot.messenger.services;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import com.foxtrot.messenger.entity.TwoFactor;
import com.foxtrot.messenger.repository.TwoFactorRepository;
import com.foxtrot.messenger.repository.UserRepository;
import com.foxtrot.messenger.security.RefreshTokenService;
import com.foxtrot.messenger.exception.custom.InvalidCredentialsException;
import org.apache.commons.codec.binary.Base32;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;

@Service
@Transactional
public class TwoFactorService {
    public static class CodeRequired extends RuntimeException {}
    private final SecureRandom random = new SecureRandom();
    private final TimeBasedOneTimePasswordGenerator totp = new TimeBasedOneTimePasswordGenerator();
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    private final TwoFactorRepository factors;
    private final UserRepository users;
    private final RefreshTokenService sessions;
    private final SecretKeySpec storageKey;

    public TwoFactorService(TwoFactorRepository factors, UserRepository users, RefreshTokenService sessions,
                            @Value("${app.otp.storage-key:}") String key) {
        this.factors = factors;
        this.users = users;
        this.sessions = sessions;
        byte[] raw = key.isBlank() ? null : Base64.getDecoder().decode(key);
        if (raw != null && raw.length != 32) throw new IllegalArgumentException("Invalid TOTP storage key");
        storageKey = raw == null ? null : new SecretKeySpec(raw, "AES");
    }

    public boolean enabled(UUID id) {
        return factors.findById(id).map(TwoFactor::enabled).orElse(false);
    }

    private TwoFactor lock(UUID id, String password) {
        var account = users.lockAccount(id);
        if (password != null && !passwords.matches(password, account.getPasswordHash())) {
            throw new InvalidCredentialsException("Неверный пароль");
        }
        return factors.findById(id).orElse(null);
    }

    public String begin(UUID id, String password) {
        if (storageKey == null) throw new IllegalArgumentException("Двухфакторный вход пока не настроен на сервере");
        TwoFactor old = lock(id, password);
        if (old != null && old.enabled()) throw new IllegalArgumentException("Двухфакторный вход уже включён");
        byte[] seed = random.generateSeed(20);
        TwoFactor record = new TwoFactor();
        record.setUserId(id);
        record.setSetupExpires(Instant.now().plusSeconds(600));
        record.setEncryptedSeed(encodeSeed(id, seed));
        factors.save(record);
        return new Base32().encodeAsString(seed);
    }

    public List<String> enable(UUID id, UUID session, String code) {
        TwoFactor factor = lock(id, null);
        if (factor == null || factor.enabled() || factor.getSetupExpires().isBefore(Instant.now())) {
            throw new IllegalArgumentException("Начните настройку заново");
        }
        verify(factor, code);
        var codes = new ArrayList<String>();
        for (int i = 0; i < 10; i++) codes.add(HexFormat.of().formatHex(random.generateSeed(16)));
        factor.setRecoveryHashes(String.join(",", codes.stream().map(this::hash).toList()));
        factor.setSetupExpires(null);
        sessions.endOthers(id, session);
        return codes;
    }

    public void disable(UUID id, String password, String code) {
        TwoFactor record = lock(id, password);
        if (record == null || !record.enabled()) throw new IllegalArgumentException("Двухфакторный вход выключен");
        verify(record, code);
        factors.delete(record);
    }

    public void verifyLogin(UUID id, String code) {
        TwoFactor record = lock(id, null);
        if (record == null || !record.enabled()) return;
        if (code == null || code.isBlank()) throw new CodeRequired();
        verify(record, code);
    }

    private void verify(TwoFactor record, String code) {
        if (code != null && code.matches("[0-9]{6}")) {
            long step = Instant.now().getEpochSecond() / 30;
            try {
                var key = new SecretKeySpec(decodeSeed(record), "HmacSHA1");
                for (long candidate = step - 1; candidate <= step + 1; candidate++) {
                    if (candidate <= record.getLastStep()) continue;
                    String expected = totp.generateOneTimePasswordString(key, Instant.ofEpochSecond(candidate * 30), Locale.ROOT);
                    if (MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII), code.getBytes(StandardCharsets.US_ASCII))) {
                        record.setLastStep(candidate);
                        return;
                    }
                }
            } catch (GeneralSecurityException ex) { throw new IllegalStateException("TOTP failed", ex); }
        } else if (code != null && code.matches("[a-f0-9]{32}") && record.getRecoveryHashes() != null) {
            var remaining = new ArrayList<>(Arrays.asList(record.getRecoveryHashes().split(",")));
            if (remaining.remove(hash(code))) {
                record.setRecoveryHashes(String.join(",", remaining));
                return;
            }
        }
        throw new InvalidCredentialsException("Неверный или уже использованный код");
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private Cipher cipher(int mode, UUID id, byte[] iv) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, storageKey, new GCMParameterSpec(128, iv));
        cipher.updateAAD(id.toString().getBytes(StandardCharsets.US_ASCII));
        return cipher;
    }

    private String encodeSeed(UUID id, byte[] seed) {
        byte[] iv = random.generateSeed(12);
        try {
            byte[] data = cipher(Cipher.ENCRYPT_MODE, id, iv).doFinal(seed);
            return Base64.getEncoder().encodeToString(java.nio.ByteBuffer.allocate(iv.length + data.length).put(iv).put(data).array());
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    private byte[] decodeSeed(TwoFactor record) {
        byte[] data = Base64.getDecoder().decode(record.getEncryptedSeed());
        try {
            return cipher(Cipher.DECRYPT_MODE, record.getUserId(), Arrays.copyOf(data, 12)).doFinal(data, 12, data.length - 12);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
