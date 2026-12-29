package com.foxtrot.messenger.services;

import com.foxtrot.messenger.entity.PendingUpload;
import com.foxtrot.messenger.repository.PendingUploadRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class UploadCleanup {
    private final PendingUploadRepository pending;
    private final FileStorageService files;
    private final JdbcTemplate db;

    public UploadCleanup(PendingUploadRepository pending, FileStorageService files, JdbcTemplate db) {
        this.pending = pending;
        this.files = files;
        this.db = db;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 300_000)
    @Transactional
    public void clean() {
        db.update("delete from upload_budgets where day < current_date - 1");
        db.update("delete from pending_registrations where expires_at < now() - interval '1 day'");
        var expired = pending.expired(Instant.now().minus(1, ChronoUnit.DAYS));
        if (expired.isEmpty()) return;
        var urls = expired.stream().map(PendingUpload::getUrl).toList();
        pending.deleteAll(expired);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                files.deleteAttachments(urls);
            }
        });
    }
}
