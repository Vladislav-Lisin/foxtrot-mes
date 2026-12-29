package com.foxtrot.messenger.config;

import com.foxtrot.messenger.entity.UserRole;
import com.foxtrot.messenger.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class AdminBootstrap implements ApplicationRunner {
    private final UserRepository users;
    private final String email;
    public AdminBootstrap(UserRepository users, @Value("${app.admin.bootstrap-email:}") String email) { this.users=users; this.email=email; }
    @Override public void run(ApplicationArguments args) {
        if (email.isBlank()) return;
        var user=users.findByEmail(email.trim()).orElseThrow(() -> new IllegalStateException("Admin bootstrap account not found"));
        if (user.getPlatformRole()!=UserRole.ADMIN) { user.setPlatformRole(UserRole.ADMIN); users.save(user); }
    }
}
