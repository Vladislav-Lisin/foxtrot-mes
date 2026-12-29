package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.dto.internal.CallEventPayload;
import com.foxtrot.messenger.services.CallService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Принимает события от media-service. Защищено InternalServiceAuthFilter + SecurityConfig (ROLE_INTERNAL_SERVICE), не пользовательский JWT. */
@RestController
@RequestMapping("/internal/calls")
public class CallWebhookController {

    private final CallService callService;

    public CallWebhookController(CallService callService) {
        this.callService = callService;
    }

    @PostMapping("/{callId}/admission")
    public ResponseEntity<Void> admission(@PathVariable UUID callId, @RequestBody Admission request) {
        callService.checkMediaAdmission(callId, request.userId(), request.issuedAt());
        return ResponseEntity.noContent().build();
    }

    public record Admission(UUID userId, long issuedAt) {}

    @PostMapping("/{callId}/events")
    public ResponseEntity<Void> handle(@PathVariable UUID callId, @RequestBody CallEventPayload payload) {
        switch (payload.getType()) {
            case "JOINED" -> callService.onParticipantJoined(callId, payload.getUserId());
            case "LEFT" -> callService.onParticipantLeft(callId, payload.getUserId());
            case "ROOM_EMPTY" -> callService.onRoomEmpty(callId);
            case "GROUP_CHANGED" -> callService.onGroupChanged(callId, payload.getUserId(), payload.getGroup());
            default -> throw new IllegalArgumentException("Unknown call event type: " + payload.getType());
        }
        return ResponseEntity.noContent().build();
    }
}
