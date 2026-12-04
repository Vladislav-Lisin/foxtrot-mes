package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.dto.request.AuthRequest;
import com.foxtrot.messenger.dto.response.AuthResponse;
import com.foxtrot.messenger.dto.request.ConfirmRegistrationRequest;
import com.foxtrot.messenger.logging.Activity;
import com.foxtrot.messenger.dto.request.RegisterRequest;
import com.foxtrot.messenger.dto.response.UserResponse;
import com.foxtrot.messenger.entity.RefreshToken;
import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.security.JwtService;
import com.foxtrot.messenger.security.RefreshTokenService;
import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.AuthService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    public AuthController(AuthService authService, JwtService jwtService, RefreshTokenService refreshTokenService) {
        this.jwtService = jwtService;
        this.authService = authService;
        this.refreshTokenService = refreshTokenService;
    }

    // Регистрация в два шага: сначала код на почту, потом подтверждение кодом
    @PostMapping("/register/start")
    public ResponseEntity<Void> startRegistration(@Valid @RequestBody RegisterRequest request) {
        authService.startRegistration(request);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/register/confirm")
    public ResponseEntity<AuthResponse> confirmRegistration(@Valid @RequestBody ConfirmRegistrationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.confirmRegistration(request));
    }

    @PostMapping("/authorization")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody AuthRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authService.toDto(principal.getUser()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestParam String refreshToken) {
        refreshTokenService.revoke(refreshToken);
        Activity.log("LOGOUT_OK");
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@RequestParam String refreshToken) {
        RefreshToken token = refreshTokenService.validate(refreshToken);
        User user = token.getUser();

        String newAccessToken = jwtService.generateToken(user.getEmail());
        RefreshToken rotated = refreshTokenService.rotate(token);

        return ResponseEntity.ok(new AuthResponse(
                authService.toDto(user),
                newAccessToken,
                rotated.getToken()
        ));
    }
}
