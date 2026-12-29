package com.foxtrot.messenger.repository;

import com.foxtrot.messenger.entity.TwoFactor;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface TwoFactorRepository extends JpaRepository<TwoFactor, UUID> {}
