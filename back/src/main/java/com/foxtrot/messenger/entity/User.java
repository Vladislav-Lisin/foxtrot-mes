package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(length = 50, nullable = false)
    private String username;

    @Column(length = 50)
    private String tag;

    @Column(length = 40, nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", length = 100, nullable = false)
    private String passwordHash;

    @Column(name = "avatar_url")
    private String avatarUrl;

    // Короткий произвольный статус (как в Instagram) - "в отпуске до 15 числа" и т.п.
    // Никакой даты/логики истечения не парсим - пользователь сам пишет что хочет и сам
    // потом убирает, это просто текст.
    @Column(name = "status_text", length = 100)
    private String statusText;

    // Постоянное описание профиля ("о себе") - в отличие от statusText не меняется по настроению.
    @Column(name = "bio", length = 200)
    private String bio;

    // Фон по умолчанию для всех чатов. Фон конкретного чата (ChatMember.backgroundUrl) важнее.
    @Column(name = "default_background_url")
    private String defaultBackgroundUrl;

    // Кто может добавлять пользователя в группы: EVERYONE (по умолчанию) или NOBODY
    @Column(name = "group_invite_policy", length = 16)
    private String groupInvitePolicy;

    // Публичный ключ личности для сквозного шифрования звонков (base64, 65 байт P-256)
    @Column(name = "hide_forward_profile")
    private Boolean hideForwardProfile;

    public boolean isHideForwardProfile() { return Boolean.TRUE.equals(hideForwardProfile); }
    public void setHideForwardProfile(boolean value) { hideForwardProfile = value; }

    @Column(name = "identity_public_key", length = 128)
    private String identityPublicKey;

    public String getIdentityPublicKey() { return identityPublicKey; }
    public void setIdentityPublicKey(String identityPublicKey) { this.identityPublicKey = identityPublicKey; }

    public String getGroupInvitePolicy() { return groupInvitePolicy; }
    public void setGroupInvitePolicy(String groupInvitePolicy) { this.groupInvitePolicy = groupInvitePolicy; }

    @Column(name = "last_seen")
    private LocalDateTime lastSeen;

    @Column(name = "created_at")
    private LocalDateTime createdAt;


    // Заготовка под роли внутри сообществ (владелец сообщества назначает участникам) -
    // пока не используется для прав доступа на платформе, см. platformRole ниже.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "role_id", nullable = false)
    private Role role;

    // Платформенная роль (админка сайта). Источник прав доступа Spring Security -
    // см. UserPrincipal.getAuthorities().
    @Enumerated(EnumType.STRING)
    @Column(name = "platform_role", nullable = false)
    private UserRole platformRole = UserRole.USER;

    @Column(name = "platform_blocked")
    private Boolean platformBlocked = false;
    @Column(name = "sessions_revoked_at") private java.time.Instant sessionsRevokedAt;

    public boolean isPlatformBlocked() { return Boolean.TRUE.equals(platformBlocked); }
    public void setPlatformBlocked(boolean value) { platformBlocked = value; }
    public java.time.Instant getSessionsRevokedAt() { return sessionsRevokedAt; }
    public void setSessionsRevokedAt(java.time.Instant value) { sessionsRevokedAt = value; }

    // getters/setters

    public UUID getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }

    public String getEmail() {
        return email;
    }

    public void setRole(Role role) {
        this.role = role;
    }
    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public String getStatusText() {
        return statusText;
    }

    public void setStatusText(String statusText) {
        this.statusText = statusText;
    }

    public String getDefaultBackgroundUrl() {
        return defaultBackgroundUrl;
    }

    public void setDefaultBackgroundUrl(String defaultBackgroundUrl) {
        this.defaultBackgroundUrl = defaultBackgroundUrl;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public LocalDateTime getLastSeen() {
        return lastSeen;
    }

    public void setLastSeen(LocalDateTime lastSeen) {
        this.lastSeen = lastSeen;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public Role getRole() {
        return role;
    }

    public UserRole getPlatformRole() {
        return platformRole;
    }

    public void setPlatformRole(UserRole platformRole) {
        this.platformRole = platformRole;
    }
}
