package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.PrivateIdentity;
import org.springframework.data.jpa.repository.*;
import java.util.UUID;

public interface PrivateIdentityRepository extends JpaRepository<PrivateIdentity, UUID> {
    @Modifying
    @Query(value = """
        insert into private_identities(user_id, public_key, backup) values (:id, :key, :backup)
        on conflict (user_id) do nothing
        """, nativeQuery = true)
    int insert(UUID id, String key, String backup);
}
