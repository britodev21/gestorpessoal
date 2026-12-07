package tech.brunobrito.gestorpessoal.auth.application;

import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

public class InvalidRefreshTokenException extends ApiException {

    public InvalidRefreshTokenException() {
        super(HttpStatus.UNAUTHORIZED, "Sessão expirada", "Sua sessão expirou. Entre novamente.");
    }
}
