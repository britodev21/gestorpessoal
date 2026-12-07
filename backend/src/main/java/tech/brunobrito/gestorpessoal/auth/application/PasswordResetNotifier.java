package tech.brunobrito.gestorpessoal.auth.application;

import java.net.URI;

/** Entrega o link de redefinição de senha ao usuário. */
public interface PasswordResetNotifier {

    void sendResetLink(String email, String name, URI link);
}
