package com.foxtrot.messenger.repository;
import com.foxtrot.messenger.entity.CommunityMember;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface CommunityMemberRepository extends JpaRepository<CommunityMember, UUID> {
    List<CommunityMember> findByUserId(UUID userId);
    List<CommunityMember> findByCommunityId(UUID communityId);
    Optional<CommunityMember> findByCommunityIdAndUserId(UUID communityId, UUID userId);
}
