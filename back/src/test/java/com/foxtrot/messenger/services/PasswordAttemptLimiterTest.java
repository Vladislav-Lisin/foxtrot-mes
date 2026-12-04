package com.foxtrot.messenger.services;

import com.foxtrot.messenger.exception.custom.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordAttemptLimiterTest {

    @Test
    void blocksClientAfterFiveFailedPasswordAttempts() {
        PasswordAttemptLimiter limiter = new PasswordAttemptLimiter();
        UUID callId = UUID.randomUUID();

        for (int i = 0; i < 5; i++) {
            limiter.recordFailure(callId, "10.0.0.1");
        }

        assertThatThrownBy(() -> limiter.ensureAllowed(callId, "10.0.0.1"))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void otherClientsAreNotBlockedByOneAttacker() {
        PasswordAttemptLimiter limiter = new PasswordAttemptLimiter();
        UUID callId = UUID.randomUUID();

        for (int i = 0; i < 5; i++) {
            limiter.recordFailure(callId, "10.0.0.1");
        }

        assertThatCode(() -> limiter.ensureAllowed(callId, "10.0.0.2")).doesNotThrowAnyException();
    }
}
