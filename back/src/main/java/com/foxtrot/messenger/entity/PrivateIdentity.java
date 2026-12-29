package com.foxtrot.messenger.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.util.UUID;

@Entity
@Table(name = "private_identities")
@Getter
@NoArgsConstructor
public class PrivateIdentity {
    @Id
    private UUID userId;
    @Column(nullable = false, length = 88)
    private String publicKey;
    @Column(nullable = false, length = 256)
    private String backup;
}
