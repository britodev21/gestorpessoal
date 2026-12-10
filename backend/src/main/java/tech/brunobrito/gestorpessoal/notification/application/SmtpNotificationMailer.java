package tech.brunobrito.gestorpessoal.notification.application;

import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;

/** O resumo diário por e-mail, sem segurar o job (RN-136). */
public class SmtpNotificationMailer implements NotificationMailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpNotificationMailer.class);

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpNotificationMailer(JavaMailSender mailSender, String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Async
    @Override
    public void sendDigest(String email, String name, String tenantName, List<Item> items) {
        String lines = items.stream()
                .map(item -> "• " + item.title() + (item.body() == null ? "" : "\n  " + item.body()) + "\n  " + item.link())
                .collect(Collectors.joining("\n\n"));
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject(items.size() == 1 ? items.getFirst().title() + " — Gestor Pessoal"
                : items.size() + " avisos de " + tenantName + " — Gestor Pessoal");
        message.setText("""
                Olá, %s.

                Os avisos de hoje em "%s":

                %s

                Para mudar o que você recebe, abra Notificações > Preferências no app.
                """.formatted(name, tenantName, lines));
        try {
            mailSender.send(message);
        } catch (MailException ex) {
            log.error("Falha ao enviar o resumo de avisos", ex);
        }
    }
}
