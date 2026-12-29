package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository extends JpaRepository<Message, UUID> {

    @Modifying
    @Transactional
    @Query("""
    update Message m
    set m.status = :status
    where m.id = :messageId
""")
    void updateStatus(UUID messageId, String status);


    @Modifying
    @Transactional
    @Query("""
    update Message m
    set m.status = 'READ'
    where m.chatId = :chatId
      and m.senderId <> :userId
""")
    void markChatMessagesAsRead(UUID chatId, UUID userId);

    @Query("""
    select count(m) from Message m
    where m.chatId = :chatId
      and m.senderId <> :userId
      and m.status <> 'READ'
""")
    long countUnread(UUID chatId, UUID userId);

    List<Message> findByChatIdOrderByCreatedAtDesc(UUID chatId);

    // "Удалить чат для всех" - переиспользует уже существующий флаг is_deleted, которым
    // отмечается удаление отдельного сообщения, просто разом на всю переписку.
    @Modifying
    @Transactional
    @Query("""
    update Message m
    set m.isDeleted = true, m.content = :empty, m.attachmentUrl = null, m.attachmentType = null,
        m.quoteText = null, m.replyToId = null, m.forwardAuthor = null, m.forwardAuthorId = null
    where m.chatId = :chatId
""")
    void clearChatContent(UUID chatId, byte[] empty);

    default void softDeleteAllByChatId(UUID chatId) {
        clearChatContent(chatId, new byte[0]);
    }

    @Modifying
    @Query("update Message m set m.quoteText = null where m.chatId = :chatId and m.replyToId = :messageId")
    void clearQuotesOf(UUID chatId, UUID messageId);

    // Пути вложений чата - чтобы удалить сами файлы вместе с перепиской
    // Полное удаление сообщений чата - только когда в группе не осталось ни одного участника
    @Modifying
    @Transactional
    @Query("delete from Message m where m.chatId = :chatId")
    void deleteAllByChatIdHard(UUID chatId);

    @Query("select m.attachmentUrl from Message m where m.chatId = :chatId and m.attachmentUrl is not null")
    List<String> findAttachmentUrlsByChatId(UUID chatId);
}
