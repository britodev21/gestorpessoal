package tech.brunobrito.gestorpessoal.auth.application;

import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;

/** Envia o link por e-mail. Assíncrono, para o tempo de resposta não revelar se o e-mail existe. */
public class SmtpPasswordResetNotifier implements PasswordResetNotifier {

    private static final Logger log = LoggerFactory.getLogger(SmtpPasswordResetNotifier.class);

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpPasswordResetNotifier(JavaMailSender mailSender, String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Async
    @Override
    public void sendResetLink(String email, String name, URI link) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("Redefinição de senha — Gestor Pessoal");
        message.setText("""
                Olá, %s.

                Recebemos um pedido para redefinir a senha da sua conta no Gestor Pessoal.
                Para criar uma nova senha, acesse o link abaixo. Ele vale por 1 hora e só pode ser usado uma vez.

                %s

                Se não foi você que pediu, ignore este e-mail. Sua senha continua a mesma.
                """.formatted(name, link));
        try {
            mailSender.send(message);
        } catch (MailException ex) {
            log.error("Falha ao enviar o e-mail de redefinição de senha", ex);
        }
    }
}
