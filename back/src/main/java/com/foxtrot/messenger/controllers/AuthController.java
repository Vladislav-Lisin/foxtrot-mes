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
import com.foxtrot.messenger.services.LoginAttemptService;
import com.foxtrot.messenger.exception.custom.InvalidCredentialsException;
import com.foxtrot.messenger.exception.custom.TooManyRequestsException;

import jakarta.validation.Valid;
import org.springframework.http.ResponseCookie;
import java.util.UUID;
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
    private final LoginAttemptService attempts;

    public AuthController(AuthService authService, JwtService jwtService, RefreshTokenService refreshTokenService, LoginAttemptService attempts) {
        this.jwtService = jwtService;
        this.authService = authService;
        this.refreshTokenService = refreshTokenService;
        this.attempts = attempts;
    }

    // Регистрация в два шага: сначала код на почту, потом подтверждение кодом
    @PostMapping("/register/start")
    public ResponseEntity<Void> startRegistration(@Valid @RequestBody RegisterRequest request) {
        authService.startRegistration(request);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/register/confirm")
    public ResponseEntity<AuthResponse> confirmRegistration(@Valid @RequestBody ConfirmRegistrationRequest request) {
        return signedIn(authService.confirmRegistration(request), HttpStatus.CREATED);
    }

    @PostMapping("/authorization")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody AuthRequest request) {
        attempts.check(request.getEmail());
        try {
            AuthResponse response = authService.login(request);
            attempts.reset(request.getEmail());
            return signedIn(response, HttpStatus.OK);
        } catch (AuthService.LegacyLogin e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header("X-Legacy-Login", "required").build();
        } catch (com.foxtrot.messenger.services.TwoFactorService.CodeRequired e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header("X-Two-Factor", "required").build();
        } catch (InvalidCredentialsException e) {
            int failures = attempts.failed(request.getEmail());
            if (failures >= 4) throw new TooManyRequestsException("Слишком много попыток. Повторите вход позже.");
            if (failures == 3) throw new InvalidCredentialsException("Неверный email или пароль. Следующая ошибка временно заблокирует вход.");
            throw e;
        }
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authService.toDto(principal.getUser()));
    }

    @org.springframework.beans.factory.annotation.Value("${app.cookie.secure:true}")
    private boolean secure;

    private String cookie(String name, String path, String value, long seconds) {
        return ResponseCookie.from(name, value).path(path).httpOnly(true).secure(secure)
                .sameSite("Strict").maxAge(seconds).build().toString();
    }

    private ResponseEntity<AuthResponse> signedIn(AuthResponse result, HttpStatus status) {
        return ResponseEntity.status(status).header("Cache-Control", "no-store")
                .header("Set-Cookie", cookie("ft_refresh", "/auth", result.getRefreshToken(), 604800),
                        cookie("ft_media", "/uploads", result.getAccessToken(), jwtService.lifetimeSeconds()))
                .body(result);
    }

    // Both cookie actions require a non-simple header. Cross-origin requests must pass CORS.
    @PostMapping(value="/logout", headers="X-Foxtrot=1")
    public ResponseEntity<Void> logout(@CookieValue(name="ft_refresh", defaultValue="") String secret) {
        refreshTokenService.revoke(secret);
        Activity.log("LOGOUT_OK");
        return ResponseEntity.noContent().header("Set-Cookie",
                cookie("ft_refresh", "/auth", "", 0), cookie("ft_media", "/uploads", "", 0)).build();
    }

    @PostMapping(value="/refresh", headers="X-Foxtrot=1")
    public ResponseEntity<AuthResponse> refresh(@CookieValue(name="ft_refresh", defaultValue="") String secret) {
        if (secret.isBlank()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        RefreshToken rotated = refreshTokenService.rotate(secret);
        User user = rotated.getUser();
        return signedIn(new AuthResponse(authService.toDto(user),
                jwtService.generateToken(user.getEmail(), rotated.getId()), rotated.getSecret()), HttpStatus.OK);
    }

    @GetMapping("/sessions")
    public java.util.List<RefreshTokenService.Session> sessions(@AuthenticationPrincipal UserPrincipal principal,
            @RequestAttribute("sessionId") UUID current) {
        return refreshTokenService.list(principal.getId(), current);
    }

    @DeleteMapping("/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void endSession(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        refreshTokenService.end(principal.getId(), id);
    }

    @DeleteMapping("/sessions/others")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void endOthers(@AuthenticationPrincipal UserPrincipal principal, @RequestAttribute("sessionId") UUID current) {
        refreshTokenService.endOthers(principal.getId(), current);
    }
}
