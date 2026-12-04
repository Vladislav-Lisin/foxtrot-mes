package com.foxtrot.messenger.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AddGroupMemberRequest {
    @NotBlank(message = "Укажите тег пользователя.")
    private String tag;
}
