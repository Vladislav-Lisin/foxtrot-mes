package com.foxtrot.messenger.services;

/** Отправка писем. Реализация выбирается настройкой app.mail.mode (smtp или log). */
public interface EmailSender {
    void sendRegistrationCode(String to, String code);
    void sendLoginCode(String to, String code);
}
