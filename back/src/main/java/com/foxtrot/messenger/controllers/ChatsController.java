package com.foxtrot.messenger.controllers;


import com.foxtrot.messenger.dto.request.AddGroupMemberRequest;
import com.foxtrot.messenger.dto.request.ChatFinderRequest;
import com.foxtrot.messenger.dto.request.EditMessageRequest;
import com.foxtrot.messenger.model.ChatMessage;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import java.util.List;
import com.foxtrot.messenger.dto.request.CreateGroupRequest;
import com.foxtrot.messenger.dto.response.ChatPreviewDTO;
import com.foxtrot.messenger.dto.request.CreatePrivateChatRequest;
import com.foxtrot.messenger.dto.response.ChatFinderResponse;
import com.foxtrot.messenger.dto.response.GetAllUserChatsPreviewResponse;
import com.foxtrot.messenger.dto.response.GetChatHistoryResponse;
import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.ChatService;
import com.foxtrot.messenger.services.ChatBroadcaster;
import com.foxtrot.messenger.dto.request.RoleChangeRequest;
import com.foxtrot.messenger.dto.response.ChatPreviewDTO;
import com.foxtrot.messenger.services.FileStorageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/chats")
public class ChatsController {
    private final ChatService chatService;
    private final SimpMessagingTemplate messagingTemplate;
    private final ChatBroadcaster chatBroadcaster;

    public ChatsController(ChatService chatService, SimpMessagingTemplate messagingTemplate, ChatBroadcaster chatBroadcaster){
        this.chatService = chatService;
        this.messagingTemplate = messagingTemplate;
        this.chatBroadcaster = chatBroadcaster;
    }

    @GetMapping("/{chatId}/messages/{messageId}/forward-author")
    public com.foxtrot.messenger.dto.response.ForwardAuthorProfile getForwardAuthor(@PathVariable UUID chatId,
            @PathVariable UUID messageId, @AuthenticationPrincipal UserPrincipal principal) {
        return chatService.getForwardAuthorProfile(chatId, messageId, principal.getId());
    }

    @GetMapping("/{chatId}/messages/{messageId}")
    public com.foxtrot.messenger.dto.response.MessageResponse getMessage(@PathVariable UUID chatId,
            @PathVariable UUID messageId, @AuthenticationPrincipal UserPrincipal principal) {
        return chatService.getReferencedMessage(chatId, messageId, principal.getId());
    }

    @PostMapping("/{chatId}/messages")
    public ChatMessage sendMessage(@PathVariable UUID chatId,
            @RequestBody com.foxtrot.messenger.dto.request.SendMessageRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        request.setChatId(chatId.toString());
        ChatMessage message = chatService.processMessage(request, principal.getId());
        if (message == null) throw new org.springframework.security.access.AccessDeniedException("Нельзя отправить сообщение в этот чат");
        chatBroadcaster.messageCreated(message);
        return message;
    }

    public record MuteRequest(boolean muted) {}

    @PutMapping("/{chatId}/mute")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mute(@PathVariable UUID chatId, @RequestBody MuteRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        chatService.setNotificationsMuted(chatId, principal.getId(), request.muted());
    }

    @PostMapping("/{chatId}/cover")
    public Map<String, String> setGroupCover(@PathVariable UUID chatId, @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal UserPrincipal principal) {
        String url = chatService.setGroupCover(chatId, principal.getId(), file);
        chatBroadcaster.previewsChanged(chatId);
        return Map.of("url", url);
    }

    @DeleteMapping("/{chatId}/cover")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetGroupCover(@PathVariable UUID chatId, @AuthenticationPrincipal UserPrincipal principal) {
        chatService.setGroupCover(chatId, principal.getId(), null);
        chatBroadcaster.previewsChanged(chatId);
    }

    @PostMapping("/finder")
    public ResponseEntity<ChatFinderResponse> findChatByTag(@Valid @RequestBody ChatFinderRequest request,
                                                              @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(chatService.findChatByTag(request, principal.getId()));
    }

    @PostMapping("/create-private")
    public ResponseEntity<ChatFinderResponse> createPrivateChat(@Valid @RequestBody CreatePrivateChatRequest request,
                                                                  @AuthenticationPrincipal UserPrincipal principal){
        UUID partnerId = UUID.fromString(request.getPartnerId());
        ChatFinderResponse response = chatService.createOrGetPrivateChatPreview(principal.getId(), partnerId);
        HttpStatus status = Boolean.TRUE.equals(response.getAlreadyExists()) ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping("/{chatId}/history")
    public ResponseEntity<GetChatHistoryResponse> getChatHistory(@PathVariable UUID chatId,
                                                 @RequestParam int page,
                                                 @RequestParam int size,
                                                 @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(chatService.getChatHistory(chatId, page, size, principal.getId()));
    }

    @GetMapping("/all-chats-preview")
    public ResponseEntity<GetAllUserChatsPreviewResponse> getAllUserChatsPreview(@AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(new GetAllUserChatsPreviewResponse(chatService.getAllUsersChatsPreview(principal.getId())));
    }

    @GetMapping("/{chatId}/search")
    public ResponseEntity<GetChatHistoryResponse> searchMessages(@PathVariable UUID chatId,
                                                                   @RequestParam String query,
                                                                   @RequestParam(defaultValue = "0") int page,
                                                                   @RequestParam(defaultValue = "20") int size,
                                                                   @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(chatService.searchMessages(chatId, query, page, size, principal.getId()));
    }

    @PostMapping("/{chatId}/background")
    public ResponseEntity<Map<String, String>> uploadChatBackground(@PathVariable UUID chatId,
                                                                       @RequestParam("file") MultipartFile file,
                                                                       @AuthenticationPrincipal UserPrincipal principal){
        String url = chatService.uploadChatBackground(chatId, principal.getId(), file);
        return ResponseEntity.ok(Map.of("backgroundUrl", url));
    }

    @DeleteMapping("/{chatId}/background")
    public ResponseEntity<Void> resetChatBackground(@PathVariable UUID chatId,
                                                      @AuthenticationPrincipal UserPrincipal principal){
        chatService.resetChatBackground(chatId, principal.getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{chatId}/block")
    public ResponseEntity<Void> blockChatPartner(@PathVariable UUID chatId,
                                                   @AuthenticationPrincipal UserPrincipal principal){
        chatService.blockChatPartner(chatId, principal.getId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{chatId}/block")
    public ResponseEntity<Void> unblockChatPartner(@PathVariable UUID chatId,
                                                     @AuthenticationPrincipal UserPrincipal principal){
        chatService.unblockChatPartner(chatId, principal.getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{chatId}/encrypted-attachments")
    public FileStorageService.StoredAttachment uploadEncrypted(@PathVariable UUID chatId,
            @AuthenticationPrincipal UserPrincipal principal, @RequestParam("file") MultipartFile file,
            @RequestParam String type) {
        return chatService.uploadEncrypted(chatId, principal.getId(), file, type);
    }

    @PostMapping("/{chatId}/attachments")
    public ResponseEntity<FileStorageService.StoredAttachment> uploadAttachment(@PathVariable UUID chatId,
                                                                                @RequestParam("file") MultipartFile file,
                                                                                @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(chatService.uploadAttachment(chatId, principal.getId(), file));
    }

    @PostMapping(value = "/{chatId}/voice", consumes = {"audio/webm", "audio/ogg", "audio/mp4"})
    public FileStorageService.StoredAttachment uploadVoice(@PathVariable UUID chatId,
            @AuthenticationPrincipal UserPrincipal principal, jakarta.servlet.http.HttpServletRequest request) throws java.io.IOException {
        return chatService.uploadVoice(chatId, principal.getId(), request);
    }

    @GetMapping("/{chatId}/media")
    public ResponseEntity<GetChatHistoryResponse> getChatMedia(@PathVariable UUID chatId,
                                                                 @RequestParam String type,
                                                                 @RequestParam(defaultValue = "0") int page,
                                                                 @RequestParam(defaultValue = "30") int size,
                                                                 @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(chatService.getChatMedia(chatId, type, page, size, principal.getId()));
    }

    @GetMapping("/{chatId}/links")
    public ResponseEntity<GetChatHistoryResponse> getChatLinks(@PathVariable UUID chatId,
                                                                 @RequestParam(defaultValue = "0") int page,
                                                                 @RequestParam(defaultValue = "30") int size,
                                                                 @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(chatService.getChatLinks(chatId, page, size, principal.getId()));
    }

    @PatchMapping("/{chatId}/messages/{messageId}")
    public ResponseEntity<Void> editMessage(@PathVariable UUID chatId,
                                              @PathVariable UUID messageId,
                                              @Valid @RequestBody EditMessageRequest request,
                                              @AuthenticationPrincipal UserPrincipal principal){
        String text = request.getContent() == null ? "" : request.getContent().trim();
        List<UUID> members = chatService.editMessage(chatId, messageId, principal.getId(), text);
        messagingTemplate.convertAndSend("/topic/chat/" + chatId, ChatMessage.builder()
                .id(messageId.toString())
                .chatId(chatId.toString())
                .content(text)
                .senderId(principal.getId().toString())
                .edited(true)
                .build());
        for (UUID memberId : members) {
            messagingTemplate.convertAndSendToUser(
                    memberId.toString(),
                    "/queue/chats",
                    chatService.buildChatPreviewForUser(chatId, memberId)
            );
        }
        return ResponseEntity.noContent().build();
    }

    // Удалить у всех - событие уходит в чат (сообщение убирается у всех) и обновляет превью участников
    @DeleteMapping("/{chatId}/messages/{messageId}/for-everyone")
    public ResponseEntity<Void> deleteMessageForEveryone(@PathVariable UUID chatId,
                                                           @PathVariable UUID messageId,
                                                           @AuthenticationPrincipal UserPrincipal principal){
        List<UUID> members = chatService.deleteMessageForEveryone(chatId, messageId, principal.getId());
        messagingTemplate.convertAndSend("/topic/chat/" + chatId, ChatMessage.builder()
                .id(messageId.toString())
                .chatId(chatId.toString())
                .deleted(true)
                .build());
        for (UUID memberId : members) {
            messagingTemplate.convertAndSendToUser(
                    memberId.toString(),
                    "/queue/chats",
                    chatService.buildChatPreviewForUser(chatId, memberId)
            );
        }
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{chatId}/messages/{messageId}/for-me")
    public ResponseEntity<Void> deleteMessageForMe(@PathVariable UUID chatId,
                                                     @PathVariable UUID messageId,
                                                     @AuthenticationPrincipal UserPrincipal principal){
        chatService.deleteMessageForMe(chatId, messageId, principal.getId());
        // Превью пересчитываем только для этого пользователя - у собеседника ничего не меняется
        messagingTemplate.convertAndSendToUser(
                principal.getId().toString(),
                "/queue/chats",
                chatService.buildChatPreviewForUser(chatId, principal.getId())
        );
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/groups")
    public ResponseEntity<ChatPreviewDTO> createGroup(@Valid @RequestBody CreateGroupRequest request,
                                                        @AuthenticationPrincipal UserPrincipal principal){
        UUID chatId = chatService.createGroup(principal.getId(), request.getTitle(), request.getMemberTags());
        chatBroadcaster.previewsChanged(chatId);
        return ResponseEntity.status(HttpStatus.CREATED).body(chatService.buildChatPreviewForUser(chatId, principal.getId()));
    }

    @PostMapping("/{chatId}/members")
    public ResponseEntity<ChatPreviewDTO> addGroupMember(@PathVariable UUID chatId,
                                                           @Valid @RequestBody AddGroupMemberRequest request,
                                                           @AuthenticationPrincipal UserPrincipal principal){
        chatBroadcaster.messageCreated(chatId, chatService.addGroupMember(chatId, principal.getId(), request.getTag()));
        return ResponseEntity.ok(chatService.buildChatPreviewForUser(chatId, principal.getId()));
    }

    @DeleteMapping("/{chatId}/members/{userId}")
    public ResponseEntity<Void> removeGroupMember(@PathVariable UUID chatId,
                                                    @PathVariable UUID userId,
                                                    @AuthenticationPrincipal UserPrincipal principal){
        chatBroadcaster.messageCreated(chatId, chatService.removeGroupMember(chatId, principal.getId(), userId));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{chatId}/members/{userId}/admin")
    public ResponseEntity<Void> setGroupAdmin(@PathVariable UUID chatId,
                                                @PathVariable UUID userId,
                                                @RequestBody RoleChangeRequest request,
                                                @AuthenticationPrincipal UserPrincipal principal){
        chatBroadcaster.messageCreated(chatId, chatService.setGroupAdmin(chatId, principal.getId(), userId, request.isAdmin()));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{chatId}/leave")
    public ResponseEntity<Void> leaveGroup(@PathVariable UUID chatId,
                                             @AuthenticationPrincipal UserPrincipal principal){
        chatBroadcaster.messageCreated(chatId, chatService.leaveGroup(chatId, principal.getId()));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{chatId}/avatar")
    public ResponseEntity<Void> setGroupAvatar(@PathVariable UUID chatId,
                                                 @RequestParam("file") MultipartFile file,
                                                 @AuthenticationPrincipal UserPrincipal principal){
        chatBroadcaster.messageCreated(chatId, chatService.setGroupAvatar(chatId, principal.getId(), file));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{chatId}/avatar")
    public ResponseEntity<Void> resetGroupAvatar(@PathVariable UUID chatId,
                                                   @AuthenticationPrincipal UserPrincipal principal){
        chatBroadcaster.messageCreated(chatId, chatService.resetGroupAvatar(chatId, principal.getId()));
        return ResponseEntity.noContent().build();
    }

    // Новая одноразовая ссылка: каждый вызов создаёт новую, старые не трогаются
    @PostMapping("/{chatId}/invites")
    public ResponseEntity<Map<String, String>> createInvite(@PathVariable UUID chatId,
                                                              @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(Map.of("token", chatService.createInvite(chatId, principal.getId())));
    }

    @GetMapping("/invites/{token}")
    public ResponseEntity<ChatService.GroupInvitePreview> previewInvite(@PathVariable String token,
                                                                          @AuthenticationPrincipal UserPrincipal principal){
        return ResponseEntity.ok(chatService.previewInvite(token, principal.getId()));
    }

    @PostMapping("/invites/{token}/join")
    public ResponseEntity<ChatPreviewDTO> joinByInvite(@PathVariable String token,
                                                         @AuthenticationPrincipal UserPrincipal principal){
        UUID chatId = chatService.chatIdOfInvite(token);
        chatBroadcaster.messageCreated(chatId, chatService.joinByInvite(token, principal.getId()));
        return ResponseEntity.ok(chatService.buildChatPreviewForUser(chatId, principal.getId()));
    }

    @PostMapping("/{chatId}/pin")
    public ResponseEntity<Void> pinChat(@PathVariable UUID chatId,
                                          @AuthenticationPrincipal UserPrincipal principal){
        chatService.pinChat(chatId, principal.getId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{chatId}/pin")
    public ResponseEntity<Void> unpinChat(@PathVariable UUID chatId,
                                            @AuthenticationPrincipal UserPrincipal principal){
        chatService.unpinChat(chatId, principal.getId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{chatId}/for-me")
    public ResponseEntity<Void> deleteChatForMe(@PathVariable UUID chatId,
                                                  @AuthenticationPrincipal UserPrincipal principal){
        chatService.deleteChatForMe(chatId, principal.getId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{chatId}/for-everyone")
    public ResponseEntity<Void> deleteChatForEveryone(@PathVariable UUID chatId,
                                                        @AuthenticationPrincipal UserPrincipal principal){
        chatService.deleteChatForEveryone(chatId, principal.getId());
        return ResponseEntity.noContent().build();
    }

}
