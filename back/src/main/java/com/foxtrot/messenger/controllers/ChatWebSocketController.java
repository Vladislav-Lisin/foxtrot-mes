package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.dto.request.ReadMessageRequest;
import com.foxtrot.messenger.dto.request.SendMessageRequest;
import com.foxtrot.messenger.services.ChatBroadcaster;
import com.foxtrot.messenger.model.ChatMessage;
import com.foxtrot.messenger.model.MessageStatus;
import com.foxtrot.messenger.repository.ChatMemberRepository;
import com.foxtrot.messenger.services.ChatService;

import com.foxtrot.messenger.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.security.Principal;
import org.springframework.security.core.Authentication;

import java.time.Instant;
import java.util.UUID;

@Controller
public class ChatWebSocketController {

    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketController.class);

    private final SimpMessagingTemplate messagingTemplate;
    private final ChatMemberRepository chatMemberRepository;
    private final ChatService chatService;

    private final ChatBroadcaster chatBroadcaster;

    public ChatWebSocketController(
            SimpMessagingTemplate messagingTemplate,
            ChatMemberRepository chatMemberRepository,
            ChatService chatService, ChatBroadcaster chatBroadcaster
    ) {
        this.messagingTemplate = messagingTemplate;
        this.chatMemberRepository = chatMemberRepository;
        this.chatService = chatService;
        this.chatBroadcaster = chatBroadcaster;
    }

    @MessageMapping("/chat")
    public void sendChatMessage(SendMessageRequest request, Principal principal) {
        try {
            if (principal == null) {
                logger.warn("WebSocket: Unauthorized message attempt - Principal is null");
                return;
            }

            if (!(principal instanceof Authentication)) {
                logger.warn("WebSocket: Invalid principal type");
                return;
            }

            Authentication authentication = (Authentication) principal;
            if (!(authentication.getPrincipal() instanceof UserPrincipal userPrincipal)) {
                logger.warn("WebSocket: Unexpected principal type: {}", authentication.getPrincipal());
                return;
            }
            UUID userId = userPrincipal.getId();

            ChatMessage message = chatService.processMessage(request, userId);

            if (message == null) {
                logger.warn("WebSocket: Message processing returned null for user: {}", userId);
                return;
            }

            chatBroadcaster.messageCreated(message);

            // отправляем статус DELIVERED отправителю
            ChatMessage delivered = ChatMessage.builder()
                    .id(message.getId())
                    .chatId(message.getChatId())
                    .senderId(message.getSenderId())
                    .content(message.getContent())
                    .timestamp(Instant.now())
                    .status(MessageStatus.DELIVERED)
                    .build();

            messagingTemplate.convertAndSendToUser(
                    userId.toString(),
                    "/queue/messages",
                    delivered
            );
        } catch (Exception e) {
            logger.error("WebSocket: Error in sendChatMessage", e);
        }
    }

    @MessageMapping("/read")
    public void readMessage(ReadMessageRequest request, Principal principal) {
        try {
            if (principal == null) {
                logger.warn("WebSocket: Unauthorized read attempt - Principal is null");
                return;
            }

            if (!(principal instanceof Authentication)) {
                logger.warn("WebSocket: Invalid principal type in readMessage");
                return;
            }

            Authentication authentication = (Authentication) principal;
            if (!(authentication.getPrincipal() instanceof UserPrincipal userPrincipal)) {
                logger.warn("WebSocket: Unexpected principal type in readMessage: {}", authentication.getPrincipal());
                return;
            }
            UUID userId = userPrincipal.getId();

            UUID chatId = UUID.fromString(request.getChatId());

            // 1. обновляем БД
            if (!chatMemberRepository.existsByChatIdAndUserId(chatId, userId)) return;
            chatService.markChatAsRead(chatId, userId);

            // 2. уведомляем остальных участников
            var members = chatMemberRepository.findByChatId(chatId);

            for (var member : members) {
            if (member.getLeftAt() != null) continue;
                // не отправляем самому себе
                if (member.getUserId().equals(userId)) continue;

                messagingTemplate.convertAndSendToUser(
                        member.getUserId().toString(),
                        "/queue/messages",
                        ChatMessage.builder()
                                .chatId(chatId.toString())
                                .status(MessageStatus.READ)
                                .timestamp(Instant.now())
                                .build()
                );
            }

            logger.info("WebSocket: Chat marked as read by user {} in chat {}", userId, chatId);
        } catch (Exception e) {
            logger.error("WebSocket: Error in readMessage", e);
        }
    }
}