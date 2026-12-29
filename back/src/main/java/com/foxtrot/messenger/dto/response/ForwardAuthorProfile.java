package com.foxtrot.messenger.dto.response;

import java.util.UUID;

public record ForwardAuthorProfile(UUID id, String username, String tag, String avatarUrl, String statusText, String bio) {}
