package com.foxtrot.messenger.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class AuthRequest {
    @NotBlank(message = "Укажите email.")
    private String email;

    @NotBlank(message = "Укажите пароль.")
    private String password;

    @jakarta.validation.constraints.Size(max = 64)
    private String code;

    @jakarta.validation.constraints.Size(max = 72)
    private String legacyPassword;

    public AuthRequest(String email, String password) {
        this.email = email;
        this.password = password;
    }
}
