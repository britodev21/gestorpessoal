package tech.brunobrito.gestorpessoal.shared.web;

import org.springframework.http.HttpStatus;

/**
 * Erro de negócio que vira uma resposta Problem Details (RFC 9457) com status, título e
 * detalhe em pt-BR. Ver {@code ApiExceptionHandler}.
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String title;

    protected ApiException(HttpStatus status, String title, String detail) {
        super(detail);
        this.status = status;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }
}
