package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name="pending_uploads")
public class PendingUpload {
    @Id private String url;
    @Column(nullable=false) private UUID chatId;
    @Column(nullable=false) private UUID userId;
    @Column(nullable=false) private String type;

    protected PendingUpload() {}

    public PendingUpload(String url, UUID chatId, UUID userId, String type) {
        this.url = url;
        this.chatId = chatId;
        this.userId = userId;
        this.type = type;
    }

    public String getType() { return type; }
}
