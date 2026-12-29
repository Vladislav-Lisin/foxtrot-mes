package com.foxtrot.messenger.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class EditMessageRequest {
    // Пустой текст допустим только для сообщения с вложением - проверяется в ChatService
    @Size(max = 1000000)
    private String content;
}
