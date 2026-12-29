package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.TwoFactorService;
import com.foxtrot.messenger.services.LoginAttemptService;
import com.foxtrot.messenger.exception.custom.InvalidCredentialsException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/settings/two-factor")
public class TwoFactorController {
    private final TwoFactorService factors;
    private final LoginAttemptService attempts;

    public TwoFactorController(TwoFactorService factors, LoginAttemptService attempts) {
        this.factors = factors;
        this.attempts = attempts;
    }

    public record Password(@NotBlank String password) {}
    public record Code(@NotBlank String code) {}
    public record Disable(@NotBlank String password, @NotBlank String code) {}

    @GetMapping
    public Map<String, Boolean> status(@AuthenticationPrincipal UserPrincipal principal) {
        return Map.of("enabled", factors.enabled(principal.getId()));
    }

    @PostMapping("/setup")
    public Map<String, String> setup(@AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody Password request) {
        return checked(principal, () -> Map.of("seed", factors.begin(principal.getId(), request.password())));
    }

    @PostMapping("/enable")
    public List<String> enable(@AuthenticationPrincipal UserPrincipal principal, @RequestAttribute UUID sessionId,
                               @Valid @RequestBody Code request) {
        return checked(principal, () -> factors.enable(principal.getId(), sessionId, request.code()));
    }

    @PostMapping("/disable")
    public void disable(@AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody Disable request) {
        checked(principal, () -> {
            factors.disable(principal.getId(), request.password(), request.code());
            return null;
        });
    }

    private <T> T checked(UserPrincipal principal, java.util.function.Supplier<T> action) {
        String email = principal.getUser().getEmail();
        attempts.check(email);
        try {
            return action.get();
        } catch (InvalidCredentialsException e) {
            attempts.failed(email);
            throw e;
        }
    }
}
