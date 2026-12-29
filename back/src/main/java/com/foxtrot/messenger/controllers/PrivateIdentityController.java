package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.PrivateMessages;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
public class PrivateIdentityController {
    private final PrivateMessages messages;
    private final com.foxtrot.messenger.services.CallService calls;

    public PrivateIdentityController(PrivateMessages messages, com.foxtrot.messenger.services.CallService calls) {
        this.calls = calls;
        this.messages = messages;
    }

    @GetMapping("/settings/private-identity")
    public PrivateMessages.Identity current(@AuthenticationPrincipal UserPrincipal principal) {
        return messages.get(principal.getId());
    }

    @PostMapping("/settings/private-identity")
    public void register(@AuthenticationPrincipal UserPrincipal principal, @RequestBody PrivateMessages.Identity identity) {
        messages.register(principal.getId(), identity);
    }

    @PutMapping("/settings/private-identity")
    public void upgrade(@AuthenticationPrincipal UserPrincipal principal, @RequestBody PrivateMessages.Identity identity) {
        messages.upgrade(principal.getId(), identity);
    }

    @GetMapping("/calls/{callId}/private-keys")
    public List<PrivateMessages.Member> participants(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID callId) {
        calls.requireParticipant(callId, principal.getId(), null);
        return messages.membersOf(calls.activeAccountIds(callId));
    }

    @GetMapping("/chats/{chatId}/private-keys")
    public List<PrivateMessages.Member> roster(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID chatId) {
        return messages.roster(chatId, principal.getId());
    }
}
