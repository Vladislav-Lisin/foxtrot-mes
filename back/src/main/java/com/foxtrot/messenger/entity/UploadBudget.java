package com.foxtrot.messenger.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "upload_budgets")
public class UploadBudget {
    @Id
    private UUID userId;
    @Column(nullable = false)
    private LocalDate day;
    @Column(nullable = false)
    private long bytes;
}
