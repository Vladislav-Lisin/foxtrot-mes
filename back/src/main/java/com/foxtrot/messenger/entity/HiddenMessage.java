package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

// "Удалить у себя": сообщение остаётся у собеседника, а у этого пользователя скрывается.
// Строка на пару (сообщение, пользователь) - выборки переписки исключают такие сообщения.
@Entity
@Table(name = "hidden_messages", uniqueConstraints = @UniqueConstraint(columnNames = {"message_id", "user_id"}))
@Getter
@Setter
public class HiddenMessage {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
