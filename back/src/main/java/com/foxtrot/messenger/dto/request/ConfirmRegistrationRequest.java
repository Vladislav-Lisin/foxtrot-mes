package com.foxtrot.messenger.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class ConfirmRegistrationRequest {
    @NotBlank(message = "Укажите email.")
    public String email;

    @NotBlank(message = "Введите код из письма.")
    @Pattern(regexp = "\\d{6}", message = "Код состоит из 6 цифр.")
    public String code;
}
