package com.foxtrot.messenger.services;

import com.foxtrot.messenger.logging.Activity;
import com.foxtrot.messenger.dto.request.AuthRequest;
import com.foxtrot.messenger.dto.request.ConfirmRegistrationRequest;
import com.foxtrot.messenger.dto.request.RegisterRequest;
import com.foxtrot.messenger.entity.PendingRegistration;
import com.foxtrot.messenger.repository.PendingRegistrationRepository;
import com.foxtrot.messenger.dto.response.AuthResponse;
import com.foxtrot.messenger.dto.response.UserResponse;
import com.foxtrot.messenger.dto.mapping.UserMapper;
import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.entity.Role;
import com.foxtrot.messenger.entity.UserRole;
import com.foxtrot.messenger.exception.custom.EntityAlreadyExistsException;
import com.foxtrot.messenger.exception.custom.InvalidCredentialsException;
import com.foxtrot.messenger.repository.UserRepository;
import com.foxtrot.messenger.repository.RoleRepository;
import com.foxtrot.messenger.security.RefreshTokenService;
import com.foxtrot.messenger.services.interfaces.IAuthService;
import com.foxtrot.messenger.security.JwtService;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Random;

@Service
public class AuthService implements IAuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final UserMapper userMapper;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final PendingRegistrationRepository pendingRegistrationRepository;
    private final EmailSender emailSender;
    private final TwoFactorService twoFactor;
    private final SecureRandom secureRandom = new SecureRandom();

    private static final int CODE_TTL_MINUTES = 10;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final int MAX_CODE_ATTEMPTS = 5;

    public AuthService(UserRepository userRepository,
                        UserMapper userMapper,
                        RoleRepository roleRepository,
                        JwtService jwtService,
                        RefreshTokenService refreshTokenService,
                        PendingRegistrationRepository pendingRegistrationRepository,
                        EmailSender emailSender, TwoFactorService twoFactor) {
        this.twoFactor = twoFactor;
        this.userRepository = userRepository;
        this.userMapper = userMapper;
        this.roleRepository = roleRepository;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.pendingRegistrationRepository = pendingRegistrationRepository;
        this.emailSender = emailSender;
    }

    public static final String DERIVED = "{ft2}";
    public static class LegacyLogin extends RuntimeException {}

    @Override
    @Transactional(noRollbackFor = TwoFactorService.CodeRequired.class)
    public AuthResponse login(AuthRequest request) {

        // Одно и то же сообщение для "нет такого email" и "неверный пароль" -
        // иначе ответ сервера позволяет перебором узнавать, какие email вообще
        // зарегистрированы.
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new InvalidCredentialsException("Неверный email или пароль."));

        String stored = user.getPasswordHash();
        boolean modern = stored.startsWith(DERIVED);
        String password = request.getPassword();
        boolean upgrade = !modern && request.getLegacyPassword() != null;
        if (!modern && password.startsWith("ft2:") && !upgrade) throw new LegacyLogin();
        String candidate = upgrade ? request.getLegacyPassword() : password;
        if ((modern && !password.startsWith("ft2:")) || !encoder.matches(candidate, modern ? stored.substring(DERIVED.length()) : stored)) {
            Activity.log("LOGIN_FAILED", "email", request.getEmail(), "reason", "bad_password");
            throw new InvalidCredentialsException("Неверный email или пароль.");
        }
        if (user.isPlatformBlocked()) throw new InvalidCredentialsException("Неверный email или пароль.");
        twoFactor.verifyLogin(user.getId(), request.getCode());
        if (upgrade && password.matches("ft2:[A-Za-z0-9+/]{43}=")) {
            user.setPasswordHash(DERIVED + encoder.encode(password));
        }
        Activity.log("LOGIN_OK", "user", user.getId());
        user.setLastSeen(LocalDateTime.now());
        userRepository.save(user); // иначе lastSeen нигде не персистится - "в сети" никогда не было бы правдой
        var session = refreshTokenService.create(user);
        String token = jwtService.generateToken(user.getEmail(), session.getId());
        String refreshToken = session.getSecret();

        return new AuthResponse(
                userMapper.toDto(user), // данные пользователя
                token,
                refreshToken
        );
    }

        /**
     * Шаг 1 регистрации: проверяем занятость, сохраняем данные как ожидающие и отправляем код на почту.
     * Пользователь создаётся только после верного кода (см. confirmRegistration).
     */
    @Override
    @Transactional
    public void startRegistration(RegisterRequest request) {
        if (userRepository.findByEmail(request.email).isPresent()) {
            throw new EntityAlreadyExistsException("Пользователь с таким email уже зарегистрирован.");
        }
        if (userRepository.findByUsername(request.username).isPresent()) {
            throw new EntityAlreadyExistsException("Это имя пользователя уже занято.");
        }

        LocalDateTime now = LocalDateTime.now();
        PendingRegistration pending = pendingRegistrationRepository.findByEmail(request.email)
                .orElseGet(PendingRegistration::new);

        if (pending.getLastSentAt() != null && pending.getLastSentAt().plusSeconds(RESEND_COOLDOWN_SECONDS).isAfter(now)) {
            throw new IllegalArgumentException("Код уже отправлен. Повторно можно запросить через минуту.");
        }

        String code = String.format("%06d", secureRandom.nextInt(1_000_000));

        pending.setEmail(request.email);
        pending.setUsername(request.username);
        pending.setPasswordHash((request.password.matches("ft2:[A-Za-z0-9+/]{43}=") ? DERIVED : "")
                + encoder.encode(request.password));
        pending.setCodeHash(encoder.encode(code));
        pending.setExpiresAt(now.plusMinutes(CODE_TTL_MINUTES));
        pending.setAttempts(0);
        pending.setLastSentAt(now);
        pendingRegistrationRepository.save(pending);

        // Если письмо не ушло, исключение откатит и сохранённый код - пользователь сможет попробовать снова
        emailSender.sendRegistrationCode(request.email, code);
        Activity.log("REGISTER_CODE_SENT", "email", request.email);
    }

    /**
     * Шаг 2 регистрации: проверяем код и создаём пользователя.
     * noRollbackFor - счётчик неверных попыток должен сохраняться, даже когда код не подошёл.
     */
    @Override
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public AuthResponse confirmRegistration(ConfirmRegistrationRequest request) {
        PendingRegistration pending = pendingRegistrationRepository.findByEmail(request.email)
                .orElseThrow(() -> new IllegalArgumentException("Код не запрашивался или уже использован. Зарегистрируйтесь заново."));

        LocalDateTime now = LocalDateTime.now();
        if (pending.getExpiresAt().isBefore(now)) {
            pendingRegistrationRepository.delete(pending);
            throw new IllegalArgumentException("Срок действия кода истёк. Зарегистрируйтесь заново.");
        }
        if (pending.getAttempts() >= MAX_CODE_ATTEMPTS) {
            pendingRegistrationRepository.delete(pending);
            throw new IllegalArgumentException("Слишком много неверных попыток. Зарегистрируйтесь заново.");
        }
        if (!encoder.matches(request.code, pending.getCodeHash())) {
            pending.setAttempts(pending.getAttempts() + 1);
            pendingRegistrationRepository.save(pending);
            Activity.log("REGISTER_CODE_WRONG", "email", request.email, "attempts", pending.getAttempts());
            throw new IllegalArgumentException("Неверный код.");
        }

        // Между шагами кто-то мог занять username или email
        if (userRepository.findByEmail(pending.getEmail()).isPresent()) {
            pendingRegistrationRepository.delete(pending);
            throw new EntityAlreadyExistsException("Пользователь с таким email уже зарегистрирован.");
        }
        if (userRepository.findByUsername(pending.getUsername()).isPresent()) {
            pendingRegistrationRepository.delete(pending);
            throw new EntityAlreadyExistsException("Это имя пользователя уже занято.");
        }

        User user = new User();
        // Отсутствие роли USER - не ошибка клиента, а не выполненная миграция/сид
        // данных на сервере, поэтому не бизнес-исключение, а инвариант (упадёт в 500).
        Role userRole = roleRepository.findByName("USER")
                .orElseThrow(() -> new IllegalStateException("Role USER not found"));

        user.setUsername(pending.getUsername());
        user.setEmail(pending.getEmail());
        user.setRole(userRole); // заготовка под роли сообществ - не участвует в правах доступа
        user.setPlatformRole(UserRole.USER);
        user.setPasswordHash(pending.getPasswordHash());
        user.setTag(generateTag());
        user.setAvatarUrl(null);
        user.setLastSeen(now);
        user.setCreatedAt(now);

        userRepository.save(user);
        pendingRegistrationRepository.delete(pending);
        Activity.log("REGISTER_OK", "user", user.getId(), "username", user.getUsername());

        var session = refreshTokenService.create(user);
        String token = jwtService.generateToken(user.getEmail(), session.getId());
        String refreshToken = session.getSecret();

        return new AuthResponse(
                userMapper.toDto(user),
                token,
                refreshToken
        );
    }

    public UserResponse toDto(User user) {
        return userMapper.toDto(user);
    }

    private String generateTag() {
        return String.valueOf(1000 + new Random().nextInt(9000));
    }
}
