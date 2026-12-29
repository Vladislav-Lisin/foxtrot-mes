package com.foxtrot.messenger.dto.response;


import lombok.Data;

import java.time.Instant;
import java.util.UUID;

@Data
public class MessageResponse {
    private UUID id;
    private UUID senderId;
    /** Текст сообщения (UTF-8), не Base64 — для корректного отображения после перезагрузки. */
    private String content;
    private Instant createdAt;
    private String status;
    private Boolean isDeleted;
    private String attachmentUrl;
    private String attachmentType;
    private com.foxtrot.messenger.dto.response.MessageReply reply;
    private String forwardAuthor;
    private boolean forwardProfile;
    private Instant editedAt;
    private String systemKind;
    private Boolean callAnswered;
    private Integer callDurationSec;
}
