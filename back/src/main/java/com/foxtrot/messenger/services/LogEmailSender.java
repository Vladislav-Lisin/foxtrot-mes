package com.foxtrot.messenger.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Только для локальной разработки (APP_MAIL_MODE=log): код пишется в лог вместо отправки письма.
 * На проде этот режим включать нельзя - код попадёт в файлы логов.
 */
@Component
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "log")
public class LogEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LogEmailSender.class);

    @Override
    public void sendLoginCode(String to, String code) {
        log.warn("[DEV] Код двухфакторного входа для {}: {}", to, code);
    }

    @Override
    public void sendRegistrationCode(String to, String code) {
        log.warn("[DEV] Код подтверждения регистрации для {}: {}", to, code);
    }
}
