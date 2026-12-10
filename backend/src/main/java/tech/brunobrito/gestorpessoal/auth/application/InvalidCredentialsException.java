package tech.brunobrito.gestorpessoal.auth.application;

import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Mesma resposta para e-mail inexistente, senha errada ou usuário bloqueado: não revela qual foi. */
public class InvalidCredentialsException extends ApiException {

    public InvalidCredentialsException() {
        super(HttpStatus.UNAUTHORIZED, "E-mail ou senha inválidos", "Confira o e-mail e a senha e tente novamente.");
    }
}
