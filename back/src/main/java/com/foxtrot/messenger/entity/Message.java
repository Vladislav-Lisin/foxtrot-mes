package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "messages", indexes=@jakarta.persistence.Index(name="idx_messages_file", columnList="attachment_url"))
public class Message {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "chat_id", nullable = false)
    private UUID chatId;

    @Column(name = "sender_id", nullable = false)
    private UUID senderId;

    @Column(name = "content", nullable = false)
    private byte[] content;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "status")
    private String status;

    @Column(name = "is_deleted")
    private Boolean isDeleted;

    // Вложение: путь вида "/uploads/<имя>" и тип IMAGE|VIDEO (null - обычное текстовое сообщение)
    @Column(name = "attachment_url", length = 512)
    private String attachmentUrl;

    @Column(name = "attachment_type", length = 16)
    private String attachmentType;

    // Время последней правки текста; null - сообщение не редактировалось
    @Column(name = "edited_at")
    private java.time.Instant editedAt;

    @Column(name = "reply_to_id")
    private UUID replyToId;
    public UUID getReplyToId() { return replyToId; }
    public void setReplyToId(UUID value) { replyToId = value; }
    @Column(name = "quote_text", columnDefinition = "text")
    private String quoteText;
    public String getQuoteText() { return quoteText; }
    public void setQuoteText(String value) { quoteText = value; }
    @Column(name = "forward_author", columnDefinition = "text")
    private String forwardAuthor;

    @Column(name = "forward_author_id")
    private UUID forwardAuthorId;

    public UUID getForwardAuthorId() { return forwardAuthorId; }
    public void setForwardAuthorId(UUID value) { forwardAuthorId = value; }
    public String getForwardAuthor() { return forwardAuthor; }
    public void setForwardAuthor(String value) { forwardAuthor = value; }

    // getters/setters

    public UUID getId() { return id; }

    public UUID getChatId() { return chatId; }
    public void setChatId(UUID chatId) { this.chatId = chatId; }

    public UUID getSenderId() { return senderId; }
    public void setSenderId(UUID senderId) { this.senderId = senderId; }

    public byte[] getContent() { return content; }
    public void setContent(byte[] content) { this.content = content; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getAttachmentUrl() { return attachmentUrl; }
    public void setAttachmentUrl(String attachmentUrl) { this.attachmentUrl = attachmentUrl; }

    public String getAttachmentType() { return attachmentType; }
    public void setAttachmentType(String attachmentType) { this.attachmentType = attachmentType; }

    // Системное сообщение: CREATED/ADDED/JOINED/LEFT/REMOVED/ADMIN/AVATAR; null - обычное сообщение
    @Column(name = "system_kind", length = 32)
    private String systemKind;

    // Кого касается событие (добавлен/удалён/назначен). Имена подставляем при выдаче, а не храним.
    @Column(name = "system_target_id")
    private UUID systemTargetId;

    // Для сообщения о звонке: ответил ли кто-то кроме инициатора и сколько длился разговор (сек)
    @Column(name = "call_answered")
    private Boolean callAnswered;

    @Column(name = "call_duration_sec")
    private Integer callDurationSec;

    public Boolean getCallAnswered() { return callAnswered; }
    public void setCallAnswered(Boolean callAnswered) { this.callAnswered = callAnswered; }
    public Integer getCallDurationSec() { return callDurationSec; }
    public void setCallDurationSec(Integer callDurationSec) { this.callDurationSec = callDurationSec; }

    public String getSystemKind() { return systemKind; }
    public void setSystemKind(String systemKind) { this.systemKind = systemKind; }
    public UUID getSystemTargetId() { return systemTargetId; }
    public void setSystemTargetId(UUID systemTargetId) { this.systemTargetId = systemTargetId; }

    public java.time.Instant getEditedAt() { return editedAt; }
    public void setEditedAt(java.time.Instant editedAt) { this.editedAt = editedAt; }

    public Boolean getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Boolean isDeleted) { this.isDeleted = isDeleted; }
}