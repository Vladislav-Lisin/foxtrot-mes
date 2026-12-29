package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.repository.BlockedUserRepository;
import com.foxtrot.messenger.repository.UserRepository;
import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.BlockService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/settings/privacy")
public class PrivacyController {
    private final BlockService blocks;
    private final BlockedUserRepository blocked;
    private final UserRepository users;

    public PrivacyController(BlockService blocks, BlockedUserRepository blocked, UserRepository users) {
        this.blocks = blocks;
        this.blocked = blocked;
        this.users = users;
    }

    public record Blocked(UUID id, String username, String tag, String avatarUrl) {}
    public record Privacy(boolean hidden, List<Blocked> blocked) {}

    @GetMapping("/account")
    public Privacy get(@AuthenticationPrincipal UserPrincipal principal) {
        var ids = blocked.findByBlockerIdOrderByCreatedAtDesc(principal.getId()).stream()
                .map(entry -> entry.getBlockedId()).toList();
        return new Privacy(principal.getUser().isHideForwardProfile(), users.findAllById(ids).stream()
                .map(u -> new Blocked(u.getId(), u.getUsername(), u.getTag(), u.getAvatarUrl())).toList());
    }

    @PutMapping("/hidden")
    public void hidden(@AuthenticationPrincipal UserPrincipal principal, @RequestBody Hidden request) {
        users.setHideForwardProfile(principal.getId(), request.hidden());
    }

    public record Hidden(boolean hidden) {}

    @DeleteMapping("/blocked/{id}")
    public void unblock(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        blocks.unblock(principal.getId(), id);
    }
}
