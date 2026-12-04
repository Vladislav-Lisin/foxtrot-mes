package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

// Регистрация, которая ждёт подтверждения почты. Пользователя в users пока нет:
// он создаётся только после верного кода (см. AuthService.confirmRegistration).
@Entity
@Table(name = "pending_registrations")
@Getter
@Setter
public class PendingRegistration {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String username;

    // Пароль сразу хешируем - в открытом виде он нигде не хранится
    @Column(nullable = false)
    private String passwordHash;

    // Код тоже хранится только хешем
    @Column(nullable = false)
    private String codeHash;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private LocalDateTime lastSentAt;
}
