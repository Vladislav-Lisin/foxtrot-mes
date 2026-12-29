package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "communities")
public class Community {
    @Id @GeneratedValue private UUID id;
    @Column(nullable = false, length = 100) private String name;
    @Column(nullable = false) private UUID ownerId;
    @Column(nullable = false) private boolean publicAccess;
    @Column(nullable = false) private Instant createdAt;
    @Column(name = "avatar_url") private String avatarUrl;
    public UUID getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public UUID getOwnerId() { return ownerId; }
    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }
    public boolean isPublicAccess() { return publicAccess; }
    public void setPublicAccess(boolean value) { publicAccess = value; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
}
