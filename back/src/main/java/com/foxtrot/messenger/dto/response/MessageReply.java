package com.foxtrot.messenger.dto.response;
public record MessageReply(String messageId, String author, String text, boolean quote, boolean unavailable) {}
