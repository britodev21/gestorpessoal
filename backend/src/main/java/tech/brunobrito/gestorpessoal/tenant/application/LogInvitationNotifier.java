package tech.brunobrito.gestorpessoal.tenant.application;

import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Sem servidor de e-mail ({@code spring.mail.host}), o link do convite vai para o log (desenvolvimento). */
public class LogInvitationNotifier implements InvitationNotifier {

    private static final Logger log = LoggerFactory.getLogger(LogInvitationNotifier.class);

    @Override
    public void sendInvitation(String email, String inviterName, String tenantName, URI link) {
        log.info("Convite de {} para {} no espaço \"{}\": {}", inviterName, email, tenantName, link);
    }
}
