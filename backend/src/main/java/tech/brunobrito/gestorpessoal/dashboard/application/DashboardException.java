package tech.brunobrito.gestorpessoal.dashboard.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros da visão geral e da agenda (docs/architecture.md §10.7). */
public class DashboardException extends ApiException {

    private DashboardException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    static DashboardException invalidMonth() {
        return new DashboardException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                Map.of("month", "Use o formato aaaa-mm."));
    }

    static DashboardException invalidPeriod() {
        return new DashboardException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                Map.of("period", "Use DAY, WEEK ou MONTH."));
    }

    static DashboardException invalidDate() {
        return new DashboardException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                Map.of("date", "Use o formato aaaa-mm-dd."));
    }
}
