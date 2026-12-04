package com.foxtrot.messenger.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class GroupMemberDTO {
    private String id;
    private String username;
    private String tag;
    private String avatarUrl;
    // owner / admin / member
    private String role;
    // Онлайн сейчас (в сети за последние несколько минут) и время последнего входа
    private Boolean online;
    private String lastSeenAt;
}
