package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.PendingUpload;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;

public interface PendingUploadRepository extends JpaRepository<PendingUpload, String> {
    @Query(value = """
        select * from pending_uploads where created_at < :cutoff
        order by created_at limit 100 for update skip locked
        """, nativeQuery = true)
    java.util.List<PendingUpload> expired(java.time.Instant cutoff);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PendingUpload> findByUrlAndChatIdAndUserId(String url, UUID chatId, UUID userId);
}
