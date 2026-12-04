package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.ChatInvite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ChatInviteRepository extends JpaRepository<ChatInvite, UUID> {

    Optional<ChatInvite> findByToken(String token);

    // Атомарно "занимаем" приглашение: вернёт 1 только тому, кто первым перешёл по ссылке.
    // Две одновременных попытки не могут обе пройти - второй получит 0.
    @Modifying
    @Transactional
    @Query("""
            update ChatInvite i
            set i.usedBy = :userId, i.usedAt = :now
            where i.token = :token and i.usedBy is null and i.expiresAt > :now
            """)
    int markUsed(String token, UUID userId, Instant now);

    @Modifying
    @Transactional
    @Query("delete from ChatInvite i where i.chatId = :chatId")
    void deleteByChatId(UUID chatId);
}
