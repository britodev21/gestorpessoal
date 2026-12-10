package tech.brunobrito.gestorpessoal.loan.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros de negócio dos empréstimos (docs/architecture.md §10.13). */
public class LoanException extends ApiException {

    private LoanException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    static LoanException notFound() {
        return new LoanException(HttpStatus.NOT_FOUND, "Empréstimo não encontrado", "O contrato não existe.", Map.of());
    }

    static LoanException canceled() {
        return new LoanException(HttpStatus.CONFLICT, "Contrato cancelado", "Este contrato já foi cancelado.", Map.of());
    }

    static LoanException invalid(Map<String, String> errors) {
        return new LoanException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.", errors);
    }
}
