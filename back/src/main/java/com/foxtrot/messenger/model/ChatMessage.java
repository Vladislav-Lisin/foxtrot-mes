package com.foxtrot.messenger.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;

import java.time.Instant;


@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ChatMessage {

    @Id
    private String id;

    private String chatId;

    private String senderId;

    private String content;

    private Instant timestamp;

    private MessageStatus status;

    private String attachmentUrl;

    private String attachmentType;
    private com.foxtrot.messenger.dto.response.MessageReply reply;
    private String forwardAuthor;
    private boolean forwardProfile;

    // true - сообщение удалено у всех: клиенты убирают его из переписки по id
    private Boolean deleted;

    // true - текст изменён: клиенты обновляют его по id без добавления нового сообщения
    private Boolean edited;

    // Системное сообщение ("A добавил(а) B") - клиент показывает его по центру, без пузыря
    private String systemKind;

    private Boolean callAnswered;

    private Integer callDurationSec;
}
