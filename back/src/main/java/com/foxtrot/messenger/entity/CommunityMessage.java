package com.foxtrot.messenger.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity
@Table(name = "community_messages")
public class CommunityMessage {
    @Id @GeneratedValue private UUID id;
    @Column(nullable = false) private UUID channelId;
    @Column(nullable = false) private UUID senderId;
    @Column(nullable = false, length = 4000) private String content;
    @Column(nullable = false) private Instant createdAt;
    public UUID getId() { return id; }
    public UUID getChannelId() { return channelId; }
    public void setChannelId(UUID value) { channelId = value; }
    public UUID getSenderId() { return senderId; }
    public void setSenderId(UUID value) { senderId = value; }
    public String getContent() { return content; }
    public void setContent(String value) { content = value; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant value) { createdAt = value; }
}
