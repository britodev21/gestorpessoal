package tech.brunobrito.gestorpessoal.notification.application;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Sem servidor de e-mail ({@code spring.mail.host}), o resumo vai para o log (desenvolvimento). */
public class LogNotificationMailer implements NotificationMailer {

    private static final Logger log = LoggerFactory.getLogger(LogNotificationMailer.class);

    @Override
    public void sendDigest(String email, String name, String tenantName, List<Item> items) {
        log.info("Resumo de avisos para {} ({}): {} aviso(s)", email, tenantName, items.size());
    }
}
