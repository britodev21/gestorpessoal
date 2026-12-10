package tech.brunobrito.gestorpessoal.tenant.application;

import java.net.URI;

/** Entrega o link do convite (RN-125). */
public interface InvitationNotifier {

    void sendInvitation(String email, String inviterName, String tenantName, URI link);
}
