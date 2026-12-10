package tech.brunobrito.gestorpessoal.tenant.application;

import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;

/** Envia o convite por e-mail, sem segurar a resposta da API (RN-125). */
public class SmtpInvitationNotifier implements InvitationNotifier {

    private static final Logger log = LoggerFactory.getLogger(SmtpInvitationNotifier.class);

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpInvitationNotifier(JavaMailSender mailSender, String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Async
    @Override
    public void sendInvitation(String email, String inviterName, String tenantName, URI link) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject(inviterName + " convidou você para o Gestor Pessoal");
        message.setText("""
                Olá.

                %s convidou você para o espaço financeiro "%s" no Gestor Pessoal.

                Para aceitar, acesse o link abaixo. Se ainda não tem conta, crie uma com este e-mail. O convite vale por 7 dias.

                %s

                Se não conhece quem convidou, ignore este e-mail.
                """.formatted(inviterName, tenantName, link));
        try {
            mailSender.send(message);
        } catch (MailException ex) {
            log.error("Falha ao enviar o e-mail de convite", ex);
        }
    }
}
