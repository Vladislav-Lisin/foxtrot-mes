package com.foxtrot.messenger.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chats")
public class Chats {
    @Id
    @GeneratedValue
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private ChatType type;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_message_id")
    private UUID lastMessageId;

    @Column(name = "last_message_at")
    private Instant lastMessageAt;

    public UUID getId() {
        return id;
    }

    public ChatType getType() {
        return type;
    }

    public void setType(ChatType type) {
        this.type = type;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public UUID getLastMessageId() {
        return lastMessageId;
    }

    public void setLastMessageId(UUID lastMessageId) {
        this.lastMessageId = lastMessageId;
    }

    public Instant getLastMessageAt() {
        return lastMessageAt;
    }

    public void setLastMessageAt(Instant lastMessageAt) {
        this.lastMessageAt = lastMessageAt;
    }

    // Владелец "Избранного" (чат пользователя с самим собой). unique: в базе не может быть
    // двух "Избранных" у одного пользователя, даже если два запроса создают его одновременно -
    // второй получит ошибку уникальности и возьмёт уже созданный чат (см. ChatService.ensureSavedChat).
    // null у обычных чатов: в PostgreSQL несколько null в unique-колонке допустимы.
    @Column(name = "saved_owner_id", unique = true)
    private UUID savedOwnerId;

    public UUID getSavedOwnerId() {
        return savedOwnerId;
    }

    public void setSavedOwnerId(UUID savedOwnerId) {
        this.savedOwnerId = savedOwnerId;
    }

    public Boolean getSaved() {
        return savedOwnerId != null;
    }

    // Название группы (только для ChatType.GROUP)
    @Column(name = "title", length = 100)
    private String title;

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    // Фото группы (только для ChatType.GROUP), null - стандартная картинка
    @Column(name = "avatar_url", length = 512)
    private String avatarUrl;

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    @Column(name = "cover_url", length = 512)
    private String coverUrl;

    public String getCoverUrl() { return coverUrl; }
    public void setCoverUrl(String value) { coverUrl = value; }
}
