package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "community_members", uniqueConstraints = @UniqueConstraint(columnNames = {"community_id", "user_id"}))
public class CommunityMember {
    @Id @GeneratedValue private UUID id;
    @Column(name = "community_id", nullable = false) private UUID communityId;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(nullable = false, length = 24) private String role;
    public UUID getCommunityId() { return communityId; }
    public void setCommunityId(UUID value) { communityId = value; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID value) { userId = value; }
    public String getRole() { return role; }
    public void setRole(String value) { role = value; }

    @Column(name = "notifications_muted")
    private Boolean notificationsMuted;

    public boolean isNotificationsMuted() { return Boolean.TRUE.equals(notificationsMuted); }
    public void setNotificationsMuted(boolean muted) { notificationsMuted = muted; }
}
