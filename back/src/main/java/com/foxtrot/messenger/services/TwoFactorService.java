package com.foxtrot.messenger.services;

import com.foxtrot.messenger.entity.TwoFactor;
import com.foxtrot.messenger.repository.TwoFactorRepository;
import com.foxtrot.messenger.repository.UserRepository;
import com.foxtrot.messenger.security.RefreshTokenService;
import com.foxtrot.messenger.exception.custom.InvalidCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.security.SecureRandom;
import java.util.*;

@Service
@Transactional
public class TwoFactorService {
    public static class CodeRequired extends RuntimeException {}
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    private final TwoFactorRepository factors;
    private final UserRepository users;
    private final RefreshTokenService sessions;
    private final EmailSender mail;

    public TwoFactorService(TwoFactorRepository factors, UserRepository users, RefreshTokenService sessions,
                            EmailSender mail) {
        this.factors = factors;
        this.users = users;
        this.sessions = sessions;
        this.mail = mail;
    }

    public boolean enabled(UUID id) {
        return factors.findById(id).map(TwoFactor::enabled).orElse(false);
    }

    private TwoFactor lock(UUID id, String password) {
        var account = users.lockAccount(id);
        String hash = account.getPasswordHash();
        if (hash.startsWith(AuthService.DERIVED)) hash = hash.substring(AuthService.DERIVED.length());
        if (password != null && !passwords.matches(password, hash)) {
            throw new InvalidCredentialsException("Неверный пароль");
        }
        return factors.findById(id).orElse(null);
    }

    public void begin(UUID id, String password) {
        var record = lock(id, password);
        if (record == null) {
            record = new TwoFactor();
            record.setUserId(id);
            record.setSetupExpires(Instant.now().plusSeconds(300));
        }
        if (!record.enabled()) {
            record.setSetupExpires(Instant.now().plusSeconds(300));
            record.setEncryptedSeed("email");
        }
        issue(record, record.enabled() ? "disable" : "enable");
    }

    private void issue(TwoFactor record, String purpose) {
        Instant now = Instant.now();
        if (record.getChallengePurpose() != null && record.getChallengeExpires() != null && record.getChallengeExpires().isAfter(now.plusSeconds(240))) {
            if (purpose.equals(record.getChallengePurpose())) return;
            throw new IllegalArgumentException("Повторите запрос через минуту");
        }
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        record.setChallengeHash(passwords.encode(code));
        record.setChallengeExpires(now.plusSeconds(300));
        record.setChallengePurpose(purpose);
        factors.save(record);
        mail.sendLoginCode(users.findById(record.getUserId()).orElseThrow().getEmail(), code);
    }

    public void enable(UUID id, UUID session, String code) {
        var record = lock(id, null);
        verify(record, "enable", code);
        record.setSetupExpires(null);
        sessions.endOthers(id, session);
    }

    public void disable(UUID id, String password, String code) {
        var record = lock(id, password);
        verify(record, "disable", code);
        factors.delete(record);
    }

    @Transactional(noRollbackFor = CodeRequired.class)
    public void verifyLogin(UUID id, String code) {
        var record = lock(id, null);
        if (record == null || !record.enabled()) return;
        if (code == null || code.isBlank()) {
            issue(record, "login");
            throw new CodeRequired();
        }
        verify(record, "login", code);
        record.setEncryptedSeed("email");
        record.setRecoveryHashes(null);
    }

    private void verify(TwoFactor record, String purpose, String code) {
        if (record == null || !purpose.equals(record.getChallengePurpose())
                || record.getChallengeExpires().isBefore(Instant.now())
                || code == null || !code.matches("[0-9]{6}") || !passwords.matches(code, record.getChallengeHash())) {
            throw new InvalidCredentialsException("Неверный, просроченный или уже использованный код");
        }
        record.setChallengeHash(null);
        record.setChallengePurpose(null);
    }
}
