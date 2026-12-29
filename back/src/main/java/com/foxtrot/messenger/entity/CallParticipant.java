package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@Setter
@Table(name = "call_participants")
public class CallParticipant {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "call_id", nullable = false)
    private UUID callId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "left_at")
    private Instant leftAt;

    // историческая запись группы (аудио-команды) участника - НЕ источник истины для
    // живой маршрутизации звука во время звонка, та живёт в памяти media-service
    // Имя гостя (для гостей без учётной записи); null у обычных участников
    @Column(name = "display_name", length = 64)
    private String displayName;

    // Удалён создателем: повторно войти по той же учётной записи нельзя
    @Column(name = "kicked")
    private Boolean kicked;

    public Boolean getKicked() { return kicked; }
    public void setKicked(Boolean kicked) { this.kicked = kicked; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    @Column(name = "guest_grant", length = 36)
    private String guestGrant;

    @Column(name = "group_tag")
    private String groupTag;
}
