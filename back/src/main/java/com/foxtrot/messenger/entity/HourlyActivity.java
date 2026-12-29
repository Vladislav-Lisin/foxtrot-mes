package com.foxtrot.messenger.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name = "hourly_activity", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "hour_start"}))
public class HourlyActivity {
    @Id @GeneratedValue private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "hour_start", nullable = false) private Instant hourStart;
}
