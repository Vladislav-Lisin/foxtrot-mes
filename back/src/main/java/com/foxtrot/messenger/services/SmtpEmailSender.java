package com.foxtrot.messenger.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "smtp", matchIfMissing = true)
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpEmailSender(JavaMailSender mailSender, @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void sendRegistrationCode(String to, String code) {
        send(to, "Код подтверждения Foxtrot", "Ваш код подтверждения: " + code + "\n\n"
                + "Код действует 10 минут. Если вы не регистрировались в Foxtrot, просто проигнорируйте письмо.");
    }

    @Override
    public void sendLoginCode(String to, String code) {
        send(to, "Код безопасности Foxtrot", "Код для входа или изменения двухфакторной защиты: " + code
                + "\n\nКод действует 5 минут. Никому его не сообщайте.");
    }

    private void send(String to, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        mailSender.send(message);
    }
}
