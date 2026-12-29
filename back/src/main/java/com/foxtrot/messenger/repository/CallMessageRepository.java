package com.foxtrot.messenger.repository;
import com.foxtrot.messenger.entity.CallMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
public interface CallMessageRepository extends JpaRepository<CallMessage, UUID> {
    List<CallMessage> findByCallIdOrderByCreatedAtDesc(UUID callId, Pageable pageable);
}
