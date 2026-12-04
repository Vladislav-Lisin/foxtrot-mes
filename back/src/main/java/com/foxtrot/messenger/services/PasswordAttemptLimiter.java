package com.foxtrot.messenger.services;

import com.foxtrot.messenger.exception.custom.TooManyRequestsException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Ограничение перебора пароля конференции: не больше MAX_PER_CLIENT неверных попыток с одного адреса
 * и MAX_PER_CALL на всю конференцию за WINDOW (защита и от одного злоумышленника, и от распределённого).
 */
@Component
public class PasswordAttemptLimiter {

    private static final int MAX_PER_CLIENT = 5;
    private static final int MAX_PER_CALL = 30;
    private static final Duration WINDOW = Duration.ofMinutes(10);

    private final Map<String, Deque<Instant>> failures = new HashMap<>();

    /** Бросает TooManyRequestsException, если лимит уже исчерпан - до проверки пароля. */
    public synchronized void ensureAllowed(UUID callId, String clientIp) {
        check(clientKey(callId, clientIp), MAX_PER_CLIENT);
        check(callKey(callId), MAX_PER_CALL);
    }

    public synchronized void recordFailure(UUID callId, String clientIp) {
        add(clientKey(callId, clientIp));
        add(callKey(callId));
    }

    private void check(String key, int max) {
        Deque<Instant> attempts = failures.get(key);
        if (attempts == null) return;
        prune(attempts);
        if (attempts.size() >= max) {
            throw new TooManyRequestsException("Слишком много неверных паролей. Попробуйте через 10 минут.");
        }
    }

    private void add(String key) {
        Deque<Instant> attempts = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
        prune(attempts);
        attempts.addLast(Instant.now());
    }

    private void prune(Deque<Instant> attempts) {
        Instant cutoff = Instant.now().minus(WINDOW);
        while (!attempts.isEmpty() && attempts.peekFirst().isBefore(cutoff)) {
            attempts.pollFirst();
        }
    }

    private static String clientKey(UUID callId, String clientIp) {
        return "client:" + callId + ":" + (clientIp == null ? "unknown" : clientIp);
    }

    private static String callKey(UUID callId) {
        return "call:" + callId;
    }
}
