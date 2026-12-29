package com.foxtrot.messenger.services;

import com.foxtrot.messenger.exception.custom.TooManyRequestsException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

@Service
public class LoginAttemptService {
    private final JdbcTemplate db;
    public LoginAttemptService(JdbcTemplate db) { this.db = db; }
    private String key(String email) { return email.trim().toLowerCase(Locale.ROOT); }
    public void check(String email) {
        var locks = db.query("select locked_until from login_attempts where identifier = ?", (rs, i) -> rs.getTimestamp(1), key(email));
        if (!locks.isEmpty() && locks.get(0) != null && locks.get(0).toInstant().isAfter(Instant.now()))
            throw new TooManyRequestsException("Слишком много попыток. Повторите вход позже.");
    }
    @Transactional
    public int failed(String email) {
        String id = key(email);
        db.update("insert into login_attempts(identifier, failures) values (?, 0) on conflict (identifier) do nothing", id);
        int failures = db.queryForObject("select failures from login_attempts where identifier = ? for update", Integer.class, id) + 1;
        long minutes = failures < 4 ? 0 : failures == 4 ? 5 : failures == 5 ? 30 : Math.min(1440, 60L << Math.min(failures - 6, 5));
        db.update("update login_attempts set failures = ?, locked_until = ? where identifier = ?", failures,
                minutes == 0 ? null : java.sql.Timestamp.from(Instant.now().plus(Duration.ofMinutes(minutes))), id);
        return failures;
    }
    public void reset(String email) { db.update("delete from login_attempts where identifier = ?", key(email)); }
}
