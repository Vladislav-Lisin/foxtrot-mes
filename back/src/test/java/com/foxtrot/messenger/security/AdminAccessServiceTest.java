package com.foxtrot.messenger.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class AdminAccessServiceTest {
    @Test void sessionRequiresCorrectPasswordAndSameAdmin() {
        var service=new AdminAccessService(new BCryptPasswordEncoder().encode("test-admin-password"));
        var admin=UUID.randomUUID();
        assertThatThrownBy(() -> service.open(admin,"wrong")).isInstanceOf(AccessDeniedException.class);
        String token=service.open(admin,"test-admin-password");
        service.require(admin,token);
        assertThatThrownBy(() -> service.require(UUID.randomUUID(),token)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.require(admin,null)).isInstanceOf(AccessDeniedException.class);
    }
}
