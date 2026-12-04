package com.foxtrot.messenger.repository;
import com.foxtrot.messenger.entity.Community;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface CommunityRepository extends JpaRepository<Community, UUID> {}
