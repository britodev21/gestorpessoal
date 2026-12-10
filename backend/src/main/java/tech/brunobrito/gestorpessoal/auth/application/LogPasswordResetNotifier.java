package tech.brunobrito.gestorpessoal.auth.application;

import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Usado quando não há servidor de e-mail configurado ({@code spring.mail.host}): registra o link
 * no log. Serve apenas para desenvolvimento; em produção o SMTP é obrigatório.
 */
public class LogPasswordResetNotifier implements PasswordResetNotifier {

    private static final Logger log = LoggerFactory.getLogger(LogPasswordResetNotifier.class);

    public LogPasswordResetNotifier() {
        log.warn("spring.mail.host não configurado: links de redefinição de senha serão apenas registrados no log "
                + "(aceitável só em desenvolvimento)");
    }

    @Override
    public void sendResetLink(String email, String name, URI link) {
        log.info("Link de redefinição de senha para {}: {}", email, link);
    }
}
