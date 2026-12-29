package com.foxtrot.messenger.dto.request;

import lombok.Data;

@Data
public class SendMessageRequest {
    private String chatId;
    private String content;
    private String attachmentUrl;
    private java.util.UUID replyToId;
    private String quoteText;
    private java.util.UUID forwardMessageId;
    private boolean hideForwardAuthor;
}