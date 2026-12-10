package tech.brunobrito.gestorpessoal.notification.application;

import java.net.URI;
import java.util.List;

/** Entrega o resumo diário dos avisos novos por e-mail (RN-136). */
public interface NotificationMailer {

    /** Um aviso no e-mail, com o link completo para o app. */
    record Item(String title, String body, URI link) {
    }

    void sendDigest(String email, String name, String tenantName, List<Item> items);
}
