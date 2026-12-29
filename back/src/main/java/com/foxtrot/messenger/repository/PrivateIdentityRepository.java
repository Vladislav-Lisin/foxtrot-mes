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

    @Modifying
    @Query("update PrivateIdentity i set i.backup = :backup where i.userId = :id and i.publicKey = :key and i.backup not like 'v2:%'")
    int upgrade(UUID id, String key, String backup);
}
