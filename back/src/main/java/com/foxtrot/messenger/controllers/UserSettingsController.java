package com.foxtrot.messenger.controllers;


import com.foxtrot.messenger.dto.request.UserSettingsUpdateRequest;
import jakarta.validation.Valid;
import com.foxtrot.messenger.dto.response.UserSettingsUpdateResponse;
import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.UserSettingsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/settings")
public class UserSettingsController {

    private final UserSettingsService userSettingsService;

    public UserSettingsController(UserSettingsService userSettingsService){
        this.userSettingsService = userSettingsService;
    }

    @GetMapping("/identity-key")
    public ResponseEntity<java.util.Map<String, String>> getIdentityKey(@AuthenticationPrincipal UserPrincipal principal){
        String key = principal.getUser().getIdentityPublicKey();
        return ResponseEntity.ok(java.util.Map.of("publicKey", key == null ? "" : key));
    }

    @PutMapping("/identity-key")
    public ResponseEntity<java.util.Map<String, String>> putIdentityKey(@RequestBody java.util.Map<String, String> body,
                                                                       @AuthenticationPrincipal UserPrincipal principal){
        userSettingsService.setIdentityPublicKey(principal.getUser(), body.get("publicKey"));
        return ResponseEntity.ok(java.util.Map.of("publicKey", principal.getUser().getIdentityPublicKey()));
    }

    @GetMapping("/privacy")
    public ResponseEntity<java.util.Map<String, String>> getPrivacy(@AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(java.util.Map.of("groupInvitePolicy", userSettingsService.getGroupInvitePolicy(principal.getUser())));
    }

    @PutMapping("/privacy")
    public ResponseEntity<java.util.Map<String, String>> updatePrivacy(@Valid @RequestBody com.foxtrot.messenger.dto.request.PrivacySettingsRequest request,
                                                                      @AuthenticationPrincipal UserPrincipal principal){
        userSettingsService.setGroupInvitePolicy(principal.getUser(), request.getGroupInvitePolicy());
        return ResponseEntity.ok(java.util.Map.of("groupInvitePolicy", request.getGroupInvitePolicy()));
    }

    @PutMapping("/profile")
    public ResponseEntity<UserSettingsUpdateResponse> profileSettingsUpdate(@RequestBody UserSettingsUpdateRequest request,
                                                                              @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(userSettingsService.profileSettingsUpdate(request, principal.getUser()));
    }

    @PostMapping("/avatar")
    public ResponseEntity<UserSettingsUpdateResponse> uploadAvatar(@RequestParam("file") MultipartFile file,
                                                                     @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(userSettingsService.uploadAvatar(principal.getUser(), file));
    }

    @PostMapping("/chat-background")
    public ResponseEntity<UserSettingsUpdateResponse> uploadDefaultChatBackground(@RequestParam("file") MultipartFile file,
                                                                                    @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(userSettingsService.uploadDefaultChatBackground(principal.getUser(), file));
    }

    @DeleteMapping("/chat-background")
    public ResponseEntity<UserSettingsUpdateResponse> resetDefaultChatBackground(@AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(userSettingsService.resetDefaultChatBackground(principal.getUser()));
    }

    @DeleteMapping("/avatar")
    public ResponseEntity<UserSettingsUpdateResponse> resetAvatar(@AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(userSettingsService.resetAvatar(principal.getUser()));
    }
}
