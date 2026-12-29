package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.dto.request.CallPasswordRequest;
import com.foxtrot.messenger.dto.request.CreateCallRequest;
import com.foxtrot.messenger.dto.response.CallResponse;
import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.CallService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/calls")
public class CallController {

    private final CallService callService;

    public CallController(CallService callService) {
        this.callService = callService;
    }

    @PostMapping("/community/{communityId}/channels/{channelId}/join")
    public ResponseEntity<CallResponse> joinCommunityChannel(@PathVariable UUID communityId,
            @PathVariable UUID channelId, @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(callService.joinCommunityChannel(communityId, channelId, principal.getId()));
    }

    @GetMapping("/community/{communityId}/channels/{channelId}/participants")
    public java.util.List<UUID> communityVoiceParticipants(@PathVariable UUID communityId,
            @PathVariable UUID channelId, @AuthenticationPrincipal UserPrincipal principal) {
        return callService.communityVoiceParticipants(communityId, channelId, principal.getId());
    }

    @PostMapping
    public ResponseEntity<CallResponse> start(@Valid @RequestBody CreateCallRequest request,
                                                @AuthenticationPrincipal UserPrincipal principal) {
        boolean hasChatId = request.getChatId() != null && !request.getChatId().isBlank();
        CallResponse response = hasChatId
                ? callService.startChatCall(UUID.fromString(request.getChatId()), principal.getId())
                : callService.startStandaloneCall(principal.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{callId}")
    public ResponseEntity<CallResponse> get(@PathVariable UUID callId,
                                              @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(callService.getCall(callId, principal.getId()));
    }

    @GetMapping("/active-by-chat/{chatId}")
    public ResponseEntity<CallResponse> getActiveByChat(@PathVariable UUID chatId,
                                                          @AuthenticationPrincipal UserPrincipal principal) {
        CallResponse active = callService.getActiveCallForChat(chatId, principal.getId());
        return active != null ? ResponseEntity.ok(active) : ResponseEntity.noContent().build();
    }

    @PostMapping("/{callId}/join")
    public ResponseEntity<CallResponse> join(@PathVariable UUID callId,
                                               @RequestBody(required = false) CallPasswordRequest request,
                                               @AuthenticationPrincipal UserPrincipal principal,
                                               jakarta.servlet.http.HttpServletRequest httpRequest) {
        String password = request == null ? null : request.getPassword();
        return ResponseEntity.ok(callService.joinCall(callId, principal.getId(), password, clientIp(httpRequest)));
    }

    @PostMapping("/{callId}/participants/{userId}/kick")
    public ResponseEntity<Void> kick(@PathVariable UUID callId,
                                       @PathVariable UUID userId,
                                       @AuthenticationPrincipal UserPrincipal principal) {
        callService.kickParticipant(callId, principal.getId(), userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{callId}/info")
    public ResponseEntity<CallService.CallInfo> info(@PathVariable UUID callId, @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(callService.getCallInfo(callId, principal == null ? null : principal.getId()));
    }

    @PostMapping("/{callId}/guest-join")
    public ResponseEntity<CallResponse> guestJoin(@PathVariable UUID callId,
                                                    @RequestBody(required = false) CallPasswordRequest request,
                                                    jakarta.servlet.http.HttpServletRequest httpRequest) {
        String password = request == null ? null : request.getPassword();
        String name = request == null ? null : request.getName();
        return ResponseEntity.ok(callService.guestJoin(callId, password, name, clientIp(httpRequest)));
    }

    @GetMapping("/{callId}/keys")
    public ResponseEntity<java.util.Map<String, String>> identityKeys(@PathVariable UUID callId, @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(value = "X-Guest-Grant", required = false) String guestGrant) {
        callService.requireParticipant(callId, principal == null ? null : principal.getId(), guestGrant);
        return ResponseEntity.ok(callService.getParticipantIdentityKeys(callId));
    }

    @GetMapping(value = "/{callId}/names", params = "profiles=true")
    public ResponseEntity<java.util.Map<String, CallService.ParticipantProfile>> profiles(
            @PathVariable UUID callId, @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(value = "X-Guest-Grant", required = false) String guestGrant) {
        callService.requireParticipant(callId, principal == null ? null : principal.getId(), guestGrant);
        return ResponseEntity.ok(callService.getParticipantProfiles(callId));
    }

    @GetMapping("/{callId}/names")
    public ResponseEntity<java.util.Map<String, String>> guestNames(@PathVariable UUID callId, @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(value = "X-Guest-Grant", required = false) String guestGrant) {
        callService.requireParticipant(callId, principal == null ? null : principal.getId(), guestGrant);
        return ResponseEntity.ok(callService.getParticipantNames(callId));
    }

    @PutMapping("/{callId}/password")
    public ResponseEntity<Void> setPassword(@PathVariable UUID callId,
                                              @RequestBody CallPasswordRequest request,
                                              @AuthenticationPrincipal UserPrincipal principal) {
        callService.setCallPassword(callId, principal.getId(), request.getPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{callId}/leave")
    public ResponseEntity<Void> leave(@PathVariable UUID callId,
                                        @AuthenticationPrincipal UserPrincipal principal) {
        callService.leaveCall(callId, principal.getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{callId}/end")
    public ResponseEntity<Void> end(@PathVariable UUID callId,
                                      @AuthenticationPrincipal UserPrincipal principal) {
        callService.endCall(callId, principal.getId());
        return ResponseEntity.noContent().build();
    }

    // Адрес клиента: за nginx реальный адрес в X-Real-IP, иначе - адрес соединения
    private static String clientIp(jakarta.servlet.http.HttpServletRequest request) {
        String forwarded = request.getHeader("X-Real-IP");
        return forwarded != null && !forwarded.isBlank() ? forwarded.trim() : request.getRemoteAddr();
    }
}
