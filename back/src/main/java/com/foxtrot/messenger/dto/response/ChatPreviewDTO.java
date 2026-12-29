package com.foxtrot.messenger.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ChatPreviewDTO {

    private String chatId;
    private UserResponse partner;
    private String lastMessage;
    private Instant lastMessageAt;
    private long unreadCount;
    private String lastMessageSenderId;
    // персональный фон ИМЕННО этого чата у текущего пользователя (см. ChatMember.backgroundUrl)
    private String backgroundUrl;
    private boolean blockedByMe;
    private boolean blockedByPartner;
    // "Избранное" - чат с самим собой
    private boolean saved;
    // null - чат не закреплён у текущего пользователя
    private Instant pinnedAt;
    // Групповой чат: partner не заполняется, вместо него - название и список участников
    private boolean group;
    private String title;
    private List<GroupMemberDTO> members;
    // Имя автора последнего сообщения - в группе показываем, кто написал
    private String lastMessageSenderName;
    // Фото группы (null - стандартная картинка)
    private String groupAvatarUrl;
    // Моя роль в группе: owner/admin/member (null для личных чатов)
    private String myRole;
    // Я больше не участник группы: история доступна, писать нельзя
    private boolean leftGroup;
    private boolean notificationsMuted;
    private String groupCoverUrl;

}
