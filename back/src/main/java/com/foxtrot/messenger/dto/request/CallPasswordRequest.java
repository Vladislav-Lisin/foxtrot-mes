package com.foxtrot.messenger.dto.request;

import lombok.Data;

@Data
public class CallPasswordRequest {
    // null или пустая строка - без пароля (для PUT), либо пароль для входа
    private String password;
    // Имя гостя (только при входе гостем)
    private String name;
}
