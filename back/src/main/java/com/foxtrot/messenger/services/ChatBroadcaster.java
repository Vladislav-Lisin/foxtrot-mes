package com.foxtrot.messenger.services;

import com.foxtrot.messenger.entity.ChatMember;
import com.foxtrot.messenger.entity.Message;
import com.foxtrot.messenger.repository.ChatMemberRepository;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Рассылка изменений чата по WebSocket: само сообщение - всем, кто открыл чат,
 * и превью - каждому участнику в список чатов.
 */
@Component
public class ChatBroadcaster {

    private final SimpMessagingTemplate messagingTemplate;
    private final ChatMemberRepository chatMemberRepository;
    private final ChatService chatService;

    public ChatBroadcaster(SimpMessagingTemplate messagingTemplate,
                           ChatMemberRepository chatMemberRepository,
                           ChatService chatService) {
        this.messagingTemplate = messagingTemplate;
        this.chatMemberRepository = chatMemberRepository;
        this.chatService = chatService;
    }

    public void messageCreated(com.foxtrot.messenger.model.ChatMessage message) {
        messagingTemplate.convertAndSend("/topic/chat/" + message.getChatId(), message);
        previewsChanged(UUID.fromString(message.getChatId()));
    }

    public void messageCreated(UUID chatId, Message message) {
        messagingTemplate.convertAndSend("/topic/chat/" + chatId, chatService.toChatMessage(message));
        previewsChanged(chatId);
    }

    public void previewsChanged(UUID chatId) {
        for (ChatMember member : chatMemberRepository.findByChatId(chatId)) {
            if (member.getLeftAt() != null) continue;
            messagingTemplate.convertAndSendToUser(
                    member.getUserId().toString(),
                    "/queue/chats",
                    chatService.buildChatPreviewForUser(chatId, member.getUserId())
            );
        }
    }
}
