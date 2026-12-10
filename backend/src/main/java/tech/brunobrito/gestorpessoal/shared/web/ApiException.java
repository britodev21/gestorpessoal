package tech.brunobrito.gestorpessoal.shared.web;

import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * Erro de negócio que vira uma resposta Problem Details (RFC 9457) com status, título e
 * detalhe em pt-BR. Ver {@code ApiExceptionHandler}.
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String title;
    private final Map<String, String> fieldErrors;

    protected ApiException(HttpStatus status, String title, String detail) {
        this(status, title, detail, Map.of());
    }

    /** Com erros por campo, que o frontend mostra embaixo de cada campo (propriedade {@code errors}). */
    protected ApiException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(detail);
        this.status = status;
        this.title = title;
        this.fieldErrors = Map.copyOf(fieldErrors);
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }

    public Map<String, String> fieldErrors() {
        return fieldErrors;
    }

    /** Propriedades a mais do Problem Details (por exemplo, o recurso Pro pedido no 402). */
    public Map<String, Object> properties() {
        return Map.of();
    }
}
