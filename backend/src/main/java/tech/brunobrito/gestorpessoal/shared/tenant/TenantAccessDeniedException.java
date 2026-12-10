package tech.brunobrito.gestorpessoal.shared.tenant;

import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

public class TenantAccessDeniedException extends ApiException {

    public TenantAccessDeniedException() {
        super(HttpStatus.FORBIDDEN, "Acesso negado a este espaço financeiro",
                "Você não tem acesso a este espaço financeiro.");
    }
}
