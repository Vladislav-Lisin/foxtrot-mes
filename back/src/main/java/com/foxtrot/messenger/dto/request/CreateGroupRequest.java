package com.foxtrot.messenger.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class CreateGroupRequest {
    @NotBlank(message = "Укажите название группы.")
    @Size(max = 64, message = "Название группы - не больше 64 символов.")
    private String title;

    // Теги участников без учёта создателя (он добавляется сам)
    // Можно создать группу и без других участников - добавить их потом
    @Size(max = 50, message = "В группе может быть не больше 50 участников.")
    private List<String> memberTags = new java.util.ArrayList<>();
}
