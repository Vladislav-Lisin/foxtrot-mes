package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    boolean existsByIdAndUserIdAndValidUntilAfter(UUID id, UUID userId, java.time.Instant now);
    java.util.List<RefreshToken> findByUserIdAndValidUntilAfter(UUID userId, java.time.Instant now);
    long deleteByIdAndUserId(UUID id, UUID userId);
    long deleteByUserIdAndIdNot(UUID userId, UUID id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findByToken(String token); // ищем по строке токена

    void deleteByUserId(UUID userId); // пригодится для logout
}