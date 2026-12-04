package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.Message;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    Page<Message> findByChatId(UUID chatId, Pageable pageable);

    // content - bytea (обычный UTF-8 текст, не зашифровано, см. ChatService), поэтому
    // ILIKE работает только через convert_from - на JPQL такое не выразить, нужен нативный SQL.
    // COLLATE "und-x-icu" обязателен - у базы collation en_US.utf8 (glibc), а её case-folding
    // (как и lower()) не умеет регистронезависимо сравнивать кириллицу: 'Привет' ILIKE '%ПРИВЕТ%'
    // молча возвращает false. ICU-коллация же корректно работает с любым языком, не только ASCII.
    @Query(
        value = """
            SELECT * FROM messages m
            WHERE m.chat_id = :chatId
              AND m.is_deleted IS NOT TRUE
              AND convert_from(m.content, 'UTF8') COLLATE "und-x-icu" ILIKE CONCAT('%', :term, '%')
              AND NOT EXISTS (SELECT 1 FROM hidden_messages h WHERE h.message_id = m.id AND h.user_id = :userId)
            ORDER BY m.created_at DESC
            """,
        countQuery = """
            SELECT count(*) FROM messages m
            WHERE m.chat_id = :chatId
              AND m.is_deleted IS NOT TRUE
              AND convert_from(m.content, 'UTF8') COLLATE "und-x-icu" ILIKE CONCAT('%', :term, '%')
              AND NOT EXISTS (SELECT 1 FROM hidden_messages h WHERE h.message_id = m.id AND h.user_id = :userId)
            """,
        nativeQuery = true
    )
    Page<Message> searchByChatIdAndTerm(UUID chatId, String term, UUID userId, Pageable pageable);

    @Query("""
            SELECT m FROM Message m
            WHERE m.chatId = :chatId
              AND m.attachmentType = :type
              AND (m.isDeleted = false OR m.isDeleted IS NULL)
              AND NOT EXISTS (SELECT h FROM HiddenMessage h WHERE h.messageId = m.id AND h.userId = :userId)
            ORDER BY m.createdAt DESC
            """)
    Page<Message> findMediaByChatIdAndType(UUID chatId, String type, UUID userId, Pageable pageable);

    // Сообщения, в тексте которых есть ссылка. Саму ссылку вытаскивает фронт.
    @Query(
        value = """
            SELECT * FROM messages m
            WHERE m.chat_id = :chatId
              AND m.is_deleted IS NOT TRUE
              AND convert_from(m.content, 'UTF8') ~* 'https?://'
              AND NOT EXISTS (SELECT 1 FROM hidden_messages h WHERE h.message_id = m.id AND h.user_id = :userId)
            ORDER BY m.created_at DESC
            """,
        countQuery = """
            SELECT count(*) FROM messages m
            WHERE m.chat_id = :chatId
              AND m.is_deleted IS NOT TRUE
              AND convert_from(m.content, 'UTF8') ~* 'https?://'
              AND NOT EXISTS (SELECT 1 FROM hidden_messages h WHERE h.message_id = m.id AND h.user_id = :userId)
            """,
        nativeQuery = true
    )
    Page<Message> findLinkMessagesByChatId(UUID chatId, UUID userId, Pageable pageable);

    // История для конкретного пользователя: без удалённых у всех и скрытых у него
    @Query("""
            SELECT m FROM Message m
            WHERE m.chatId = :chatId
              AND (m.isDeleted = false OR m.isDeleted IS NULL)
              AND NOT EXISTS (SELECT h FROM HiddenMessage h WHERE h.messageId = m.id AND h.userId = :userId)
            """)
    Page<Message> findVisibleByChatId(UUID chatId, UUID userId, Pageable pageable);

    // Последнее сообщение, которое видит конкретный пользователь (без скрытых у него) - для превью
    @Query("""
            SELECT m FROM Message m
            WHERE m.chatId = :chatId
              AND (m.isDeleted = false OR m.isDeleted IS NULL)
              AND NOT EXISTS (SELECT h FROM HiddenMessage h WHERE h.messageId = m.id AND h.userId = :userId)
            ORDER BY m.createdAt DESC
            """)
    List<Message> findLatestVisibleForUser(UUID chatId, UUID userId, Pageable pageable);

    // Последние видимые сообщения чата (для пересчёта превью после удаления последнего)
    @Query("""
            SELECT m FROM Message m
            WHERE m.chatId = :chatId
              AND (m.isDeleted = false OR m.isDeleted IS NULL)
            ORDER BY m.createdAt DESC
            """)
    List<Message> findLatestVisible(UUID chatId, Pageable pageable);
}
