package com.foxtrot.messenger.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class PrivacySettingsRequest {
    @NotBlank
    @Pattern(regexp = "EVERYONE|NOBODY", message = "Допустимо: EVERYONE или NOBODY.")
    private String groupInvitePolicy;
}
