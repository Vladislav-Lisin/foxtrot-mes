package com.foxtrot.messenger.services;

import com.foxtrot.messenger.dto.mapping.UserMapper;
import com.foxtrot.messenger.dto.request.AuthRequest;
import com.foxtrot.messenger.dto.request.ConfirmRegistrationRequest;
import com.foxtrot.messenger.dto.request.RegisterRequest;
import com.foxtrot.messenger.dto.response.AuthResponse;
import com.foxtrot.messenger.dto.response.UserResponse;
import com.foxtrot.messenger.entity.RefreshToken;
import com.foxtrot.messenger.entity.PendingRegistration;
import com.foxtrot.messenger.entity.Role;
import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.entity.UserRole;
import com.foxtrot.messenger.exception.custom.EntityAlreadyExistsException;
import com.foxtrot.messenger.exception.custom.InvalidCredentialsException;
import com.foxtrot.messenger.repository.PendingRegistrationRepository;
import com.foxtrot.messenger.repository.RoleRepository;
import com.foxtrot.messenger.repository.UserRepository;
import com.foxtrot.messenger.security.JwtService;
import com.foxtrot.messenger.security.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserMapper userMapper;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private JwtService jwtService;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private PendingRegistrationRepository pendingRegistrationRepository;
    @Mock
    private EmailSender emailSender;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, userMapper, roleRepository, jwtService, refreshTokenService,
                pendingRegistrationRepository, emailSender, mock(TwoFactorService.class));
    }

    private RegisterRequest registerRequest(String username, String email) {
        RegisterRequest request = new RegisterRequest();
        request.username = username;
        request.email = email;
        request.password = "password123";
        return request;
    }

    private PendingRegistration pendingWithCode(String code, LocalDateTime expiresAt, int attempts) {
        PendingRegistration pending = new PendingRegistration();
        pending.setEmail("new@example.com");
        pending.setUsername("newuser");
        pending.setPasswordHash(new BCryptPasswordEncoder().encode("password123"));
        pending.setCodeHash(new BCryptPasswordEncoder().encode(code));
        pending.setExpiresAt(expiresAt);
        pending.setAttempts(attempts);
        pending.setLastSentAt(LocalDateTime.now().minusMinutes(5));
        return pending;
    }

    private User userWithPassword(String rawPassword) {
        User user = new User();
        user.setEmail("test@example.com");
        user.setUsername("tester");
        user.setPasswordHash(new BCryptPasswordEncoder().encode(rawPassword));
        return user;
    }

    @Test
    void loginSucceedsWithCorrectCredentials() {
        User user = userWithPassword("correct-password");
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        when(jwtService.generateToken("test@example.com", null)).thenReturn("jwt-token");
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setSecret("refresh-token");
        when(refreshTokenService.create(user)).thenReturn(refreshToken);
        when(userMapper.toDto(user)).thenReturn(new UserResponse());

        AuthResponse response = authService.login(new AuthRequest("test@example.com", "correct-password"));

        assertThat(response.getAccessToken()).isEqualTo("jwt-token");
        assertThat(response.getRefreshToken()).isEqualTo("refresh-token");
    }

    @Test
    void loginFailsWithWrongPassword() {
        User user = userWithPassword("correct-password");
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new AuthRequest("test@example.com", "wrong-password")))
                .isInstanceOf(InvalidCredentialsException.class);

        // JWT не должен выпускаться при неверном пароле
        verify(jwtService, never()).generateToken(any(), any());
    }

    @Test
    void loginFailsWithUnknownEmailAndDoesNotLeakWhichPartWasWrong() {
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        // Одно и то же сообщение что и для неверного пароля - см. комментарий в AuthService.login
        assertThatThrownBy(() -> authService.login(new AuthRequest("nobody@example.com", "whatever")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Неверный email или пароль.");
    }

    @Test
    void startRegistrationSendsCodeAndStoresOnlyHashes() {
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByUsername("newuser")).thenReturn(Optional.empty());
        when(pendingRegistrationRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());

        authService.startRegistration(registerRequest("newuser", "new@example.com"));

        ArgumentCaptor<String> sentCode = ArgumentCaptor.forClass(String.class);
        verify(emailSender).sendRegistrationCode(eq("new@example.com"), sentCode.capture());
        assertThat(sentCode.getValue()).matches("\\d{6}");

        ArgumentCaptor<PendingRegistration> saved = ArgumentCaptor.forClass(PendingRegistration.class);
        verify(pendingRegistrationRepository).save(saved.capture());
        // ни код, ни пароль не лежат в базе в открытом виде
        assertThat(saved.getValue().getCodeHash()).isNotEqualTo(sentCode.getValue());
        assertThat(saved.getValue().getPasswordHash()).isNotEqualTo("password123");
        // аккаунт не создаётся до подтверждения почты
        verify(userRepository, never()).save(any());
    }

    @Test
    void startRegistrationFailsWhenEmailAlreadyTaken() {
        when(userRepository.findByEmail("taken@example.com")).thenReturn(Optional.of(new User()));

        assertThatThrownBy(() -> authService.startRegistration(registerRequest("newuser", "taken@example.com")))
                .isInstanceOf(EntityAlreadyExistsException.class);

        verify(emailSender, never()).sendRegistrationCode(any(), any());
    }

    @Test
    void startRegistrationFailsWhenUsernameAlreadyTaken() {
        when(userRepository.findByEmail("fresh@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByUsername("takenname")).thenReturn(Optional.of(new User()));

        assertThatThrownBy(() -> authService.startRegistration(registerRequest("takenname", "fresh@example.com")))
                .isInstanceOf(EntityAlreadyExistsException.class);

        verify(emailSender, never()).sendRegistrationCode(any(), any());
    }

    @Test
    void confirmRegistrationCreatesUserWhenCodeMatches() {
        PendingRegistration pending = pendingWithCode("123456", LocalDateTime.now().plusMinutes(5), 0);
        when(pendingRegistrationRepository.findByEmail("new@example.com")).thenReturn(Optional.of(pending));
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByUsername("newuser")).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(new Role()));
        when(jwtService.generateToken("new@example.com", null)).thenReturn("jwt-token");
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setSecret("refresh-token");
        when(refreshTokenService.create(any())).thenReturn(refreshToken);
        when(userMapper.toDto(any())).thenReturn(new UserResponse());

        AuthResponse response = authService.confirmRegistration(new ConfirmRegistrationRequest() {{
            email = "new@example.com";
            code = "123456";
        }});

        ArgumentCaptor<User> savedUser = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(savedUser.capture());
        assertThat(savedUser.getValue().getUsername()).isEqualTo("newuser");
        assertThat(savedUser.getValue().getPlatformRole()).isEqualTo(UserRole.USER);
        assertThat(savedUser.getValue().getPasswordHash()).isEqualTo(pending.getPasswordHash());
        verify(pendingRegistrationRepository).delete(pending);
        assertThat(response.getAccessToken()).isEqualTo("jwt-token");
    }

    @Test
    void confirmRegistrationWithWrongCodeCountsAttemptAndCreatesNoUser() {
        PendingRegistration pending = pendingWithCode("123456", LocalDateTime.now().plusMinutes(5), 0);
        when(pendingRegistrationRepository.findByEmail("new@example.com")).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> authService.confirmRegistration(new ConfirmRegistrationRequest() {{
            email = "new@example.com";
            code = "000000";
        }})).isInstanceOf(IllegalArgumentException.class);

        assertThat(pending.getAttempts()).isEqualTo(1);
        verify(pendingRegistrationRepository).save(pending);
        verify(userRepository, never()).save(any());
    }

    @Test
    void confirmRegistrationRejectsExpiredCode() {
        PendingRegistration pending = pendingWithCode("123456", LocalDateTime.now().minusMinutes(1), 0);
        when(pendingRegistrationRepository.findByEmail("new@example.com")).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> authService.confirmRegistration(new ConfirmRegistrationRequest() {{
            email = "new@example.com";
            code = "123456";
        }})).isInstanceOf(IllegalArgumentException.class);

        verify(pendingRegistrationRepository).delete(pending);
        verify(userRepository, never()).save(any());
    }
}
