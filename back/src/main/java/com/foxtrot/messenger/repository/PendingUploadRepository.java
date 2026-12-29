package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.PendingUpload;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;

public interface PendingUploadRepository extends JpaRepository<PendingUpload, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PendingUpload> findByUrlAndChatIdAndUserId(String url, UUID chatId, UUID userId);
}
