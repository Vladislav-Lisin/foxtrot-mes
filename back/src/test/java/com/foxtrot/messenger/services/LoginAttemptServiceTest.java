package com.foxtrot.messenger.services;

import com.foxtrot.messenger.exception.custom.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class LoginAttemptServiceTest {
    @Autowired LoginAttemptService attempts;
    @Autowired JdbcTemplate db;
    @Test void escalatingLocksSurviveAndReset() {
        String email="lockout-test@example.invalid";
        attempts.reset(email);
        assertThat(attempts.failed(email)).isEqualTo(1);
        assertThat(attempts.failed(email)).isEqualTo(2);
        assertThat(attempts.failed(email)).isEqualTo(3);
        attempts.check(email);
        assertThat(attempts.failed(email)).isEqualTo(4);
        assertThatThrownBy(() -> attempts.check(email)).isInstanceOf(TooManyRequestsException.class);
        db.update("update login_attempts set locked_until = now() - interval '1 minute' where identifier=?", email);
        assertThat(attempts.failed(email)).isEqualTo(5);
        Long seconds=db.queryForObject("select extract(epoch from (locked_until-now()))::bigint from login_attempts where identifier=?", Long.class,email);
        assertThat(seconds).isBetween(1750L, 1800L);
        attempts.reset(email);
        attempts.check(email);
    }
}
