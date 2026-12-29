package com.foxtrot.messenger.security;

import com.foxtrot.messenger.entity.RefreshToken;
import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.exception.custom.InvalidTokenException;
import com.foxtrot.messenger.repository.RefreshTokenRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private final RefreshTokenRepository repository;

    public RefreshTokenService(RefreshTokenRepository repository) {
        this.repository = repository;
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private RefreshToken issue(RefreshToken row) {
        String secret = UUID.randomUUID().toString();
        row.setToken(digest(secret));
        row.setRefreshedAt(Instant.now());
        row.setValidUntil(row.getRefreshedAt().plus(7, ChronoUnit.DAYS));
        row.setExpiryDate(new java.sql.Date(row.getValidUntil().toEpochMilli()));
        RefreshToken saved = repository.save(row);
        saved.setSecret(secret);
        return saved;
    }

    @Transactional
    public RefreshToken create(User user) {
        RefreshToken row = new RefreshToken();
        row.setUser(user);
        return issue(row);
    }

    @Transactional
    public RefreshToken rotate(String secret) {
        RefreshToken row = repository.findByToken(digest(secret))
                .filter(r -> r.getValidUntil() != null && r.getValidUntil().isAfter(Instant.now()))
                .filter(r -> !r.getUser().isPlatformBlocked())
                .orElseThrow(() -> new InvalidTokenException("Сессия истекла"));
        return issue(row);
    }

    public boolean active(UUID id, UUID userId) {
        return id != null && repository.existsByIdAndUserIdAndValidUntilAfter(id, userId, Instant.now());
    }

    @Transactional
    public void revoke(String secret) {
        repository.findByToken(digest(secret)).ifPresent(repository::delete);
    }

    public record Session(UUID id, Instant refreshedAt, Instant validUntil, boolean current) {}

    public java.util.List<Session> list(UUID user, UUID current) {
        return repository.findByUserIdAndValidUntilAfter(user, Instant.now()).stream()
                .map(r -> new Session(r.getId(), r.getRefreshedAt(), r.getValidUntil(), current.equals(r.getId())))
                .toList();
    }

    @Transactional
    public void end(UUID user, UUID id) {
        repository.deleteByIdAndUserId(id, user);
    }

    @Transactional
    public void endOthers(UUID user, UUID current) {
        repository.deleteByUserIdAndIdNot(user, current);
    }
}
