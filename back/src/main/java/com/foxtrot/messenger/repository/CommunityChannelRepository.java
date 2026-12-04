package com.foxtrot.messenger.repository;
import com.foxtrot.messenger.entity.CommunityChannel;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
public interface CommunityChannelRepository extends JpaRepository<CommunityChannel, UUID> {
    List<CommunityChannel> findByCommunityIdOrderByCreatedAtAsc(UUID communityId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CommunityChannel c where c.id = :id")
    Optional<CommunityChannel> lockById(@Param("id") UUID id);
}
