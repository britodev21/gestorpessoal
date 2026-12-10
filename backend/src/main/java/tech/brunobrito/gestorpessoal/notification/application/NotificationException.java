package tech.brunobrito.gestorpessoal.notification.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros de negócio das notificações e dos limites de gasto (docs/architecture.md §10.15). */
public class NotificationException extends ApiException {

    private NotificationException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    static NotificationException notFound() {
        return new NotificationException(HttpStatus.NOT_FOUND, "Aviso não encontrado", "O aviso não existe.", Map.of());
    }

    static NotificationException limitNotFound() {
        return new NotificationException(HttpStatus.NOT_FOUND, "Limite não encontrado", "O limite não existe.", Map.of());
    }

    static NotificationException totalExists() {
        return new NotificationException(HttpStatus.CONFLICT, "Limite repetido",
                "Já existe um limite para o total do mês.", Map.of());
    }

    static NotificationException categoryExists() {
        return new NotificationException(HttpStatus.CONFLICT, "Limite repetido",
                "Já existe um limite para esta categoria.", Map.of());
    }

    static NotificationException invalid(Map<String, String> errors) {
        return new NotificationException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                errors);
    }
}
