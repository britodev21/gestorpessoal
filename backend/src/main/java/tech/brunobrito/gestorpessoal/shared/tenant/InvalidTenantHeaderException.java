package tech.brunobrito.gestorpessoal.shared.tenant;

import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

public class InvalidTenantHeaderException extends ApiException {

    private InvalidTenantHeaderException(String title, String detail) {
        super(HttpStatus.BAD_REQUEST, title, detail);
    }

    public static InvalidTenantHeaderException missing() {
        return new InvalidTenantHeaderException("Espaço financeiro não informado",
                "Envie o espaço financeiro ativo no header X-Tenant-Id.");
    }

    public static InvalidTenantHeaderException malformed() {
        return new InvalidTenantHeaderException("Espaço financeiro inválido",
                "O header X-Tenant-Id deve ser um identificador válido.");
    }
}
