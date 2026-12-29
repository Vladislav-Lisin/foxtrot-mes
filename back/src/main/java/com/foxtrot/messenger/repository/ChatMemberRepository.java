package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.ChatMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;



public interface ChatMemberRepository extends JpaRepository<ChatMember, UUID> {

    @Query("select count(m) > 0 from ChatMember m where m.chatId = :chatId and m.userId = :userId and m.leftAt is null")
    boolean existsByChatIdAndUserId(UUID chatId, UUID userId);
    List<ChatMember> findByChatId(UUID chatId);
    Optional<ChatMember> findByChatIdAndUserId(UUID chatId, UUID userId);

    // "Удалить чат для всех" - сносит членство обоих участников разом
    void deleteByChatId(UUID chatId);

    @Transactional
    @Modifying
    @Query("""
        update ChatMember cm
        set cm.lastMessageId = :messageId,
            cm.lastMessageAt = :createdAt
        where cm.chatId = :chatId
    """)
    void updateLastMessage(UUID chatId, UUID messageId, Instant createdAt);

}
