package tech.brunobrito.gestorpessoal.user.application;

import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

public class EmailAlreadyUsedException extends ApiException {

    public EmailAlreadyUsedException() {
        super(HttpStatus.CONFLICT, "E-mail já cadastrado", "Já existe uma conta com este e-mail. Entre ou recupere a senha.");
    }
}
