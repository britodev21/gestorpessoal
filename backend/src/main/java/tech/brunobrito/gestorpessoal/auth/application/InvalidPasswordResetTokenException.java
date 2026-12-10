package tech.brunobrito.gestorpessoal.auth.application;

import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

public class InvalidPasswordResetTokenException extends ApiException {

    public InvalidPasswordResetTokenException() {
        super(HttpStatus.BAD_REQUEST, "Link inválido ou expirado", "Solicite um novo link de redefinição de senha.");
    }
}
