package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "community_channel_states", uniqueConstraints = @UniqueConstraint(columnNames = {"channel_id", "user_id"}))
public class CommunityChannelState {
    @Id @GeneratedValue private UUID id;
    @Column(name = "channel_id", nullable = false) private UUID channelId;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "last_read_at") private Instant lastReadAt;
    @Column(nullable = false) private boolean muted;
}
