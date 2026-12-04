package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "community_channels")
public class CommunityChannel {
    @Id @GeneratedValue private UUID id;
    @Column(nullable = false) private UUID communityId;
    @Column(nullable = false, length = 100) private String name;
    @Column(nullable = false, length = 16) private String type;
    @Column(nullable = false) private Instant createdAt;
    public UUID getId() { return id; }
    public UUID getCommunityId() { return communityId; }
    public void setCommunityId(UUID value) { communityId = value; }
    public String getName() { return name; }
    public void setName(String value) { name = value; }
    public String getType() { return type; }
    public void setType(String value) { type = value; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant value) { createdAt = value; }
}
