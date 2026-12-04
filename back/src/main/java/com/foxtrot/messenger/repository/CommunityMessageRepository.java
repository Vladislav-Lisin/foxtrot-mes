package com.foxtrot.messenger.repository;
import com.foxtrot.messenger.entity.CommunityMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
public interface CommunityMessageRepository extends JpaRepository<CommunityMessage, UUID> {
    List<CommunityMessage> findByChannelIdOrderByCreatedAtDesc(UUID channelId, Pageable pageable);
}
