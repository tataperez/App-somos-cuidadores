package com.somoscuidadores.pv.notifications.infrastructure.email;

import com.somoscuidadores.pv.notifications.application.port.output.EmailSender;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Correo por SMTP: sirve para cualquier proveedor (Brevo, Amazon SES, Google Workspace, Mailgun...) y, en
 * desarrollo, para Mailpit. Se activa con {@code app.notifications.email.provider=smtp}.
 */
@Component
@ConditionalOnProperty(name = "app.notifications.email.provider", havingValue = "smtp")
class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mail;
    private final String from;

    SmtpEmailSender(JavaMailSender mail,
                    @Value("${app.notifications.email.from:Somos Cuidadores PV <avisos@somoscuidadores.local>}") String from) {
        this.mail = mail;
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String text) {
        send(to, subject, text, null);
    }

    @Override
    public void send(String to, String subject, String text, String html) {
        try {
            MimeMessage message = mail.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, html != null, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            if (html == null) {
                helper.setText(text, false);
            } else {
                helper.setText(text, html);
            }
            mail.send(message);
        } catch (MessagingException e) {
            throw new IllegalStateException("Correo no válido: " + e.getMessage(), e);
        }
    }
}
