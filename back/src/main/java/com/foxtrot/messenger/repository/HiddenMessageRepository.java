package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.HiddenMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

public interface HiddenMessageRepository extends JpaRepository<HiddenMessage, UUID> {
    boolean existsByMessageIdAndUserId(UUID messageId, UUID userId);

    @Modifying
    @Transactional
    @Query("delete from HiddenMessage h where h.messageId in (select m.id from Message m where m.chatId = :chatId)")
    void deleteByChatId(UUID chatId);
}
