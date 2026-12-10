package tech.brunobrito.gestorpessoal.auth.application;

import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

public class InvalidPasswordException extends ApiException {

    public InvalidPasswordException(String detail) {
        super(HttpStatus.BAD_REQUEST, "Senha inválida", detail);
    }
}
