package com.foxtrot.messenger.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AdminAccessService {
    private record Session(UUID userId, Instant expiresAt) {}
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final String passwordHash;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    public AdminAccessService(@Value("${app.admin.password-hash:}") String passwordHash) { this.passwordHash = passwordHash; }
    public String open(UUID userId, String password) {
        if (password == null || passwordHash.isBlank() || !encoder.matches(password, passwordHash)) throw new org.springframework.security.access.AccessDeniedException("Неверный пароль администратора");
        byte[] bytes = new byte[32]; new SecureRandom().nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, new Session(userId, Instant.now().plusSeconds(1800)));
        return token;
    }
    public void require(UUID userId, String token) {
        Session session = token == null ? null : sessions.get(token);
        if (session == null || !session.userId().equals(userId) || session.expiresAt().isBefore(Instant.now())) {
            if (token != null) sessions.remove(token);
            throw new org.springframework.security.access.AccessDeniedException("Сначала подтвердите пароль администратора");
        }
    }
}
