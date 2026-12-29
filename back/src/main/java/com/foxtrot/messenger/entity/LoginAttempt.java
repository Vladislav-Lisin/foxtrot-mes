package com.foxtrot.messenger.entity;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name = "login_attempts")
public class LoginAttempt {
    @Id @Column(length = 255) private String identifier;
    @Column(nullable = false) private int failures;
    private Instant lockedUntil;
}
