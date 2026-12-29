package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@Setter
@Table(name = "two_factor")
public class TwoFactor {
    @Id private UUID userId;
    @Column(nullable = false) private String encryptedSeed;
    private Instant setupExpires;
    private long lastStep;
    @Column(length = 1000) private String recoveryHashes;
    private String challengeHash;
    private Instant challengeExpires;
    private String challengePurpose;
    public boolean enabled() { return setupExpires == null; }
}
