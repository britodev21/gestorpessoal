package tech.brunobrito.gestorpessoal.schedule.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros de negócio dos lançamentos previstos e das quitações (docs/architecture.md §10.4, RN-13 a RN-15, RN-62). */
public class ScheduleException extends ApiException {

    private ScheduleException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    static ScheduleException notFound() {
        return new ScheduleException(HttpStatus.NOT_FOUND, "Lançamento não encontrado", "O lançamento não existe.",
                Map.of());
    }

    /** Editar ou cancelar um lançamento quitado: cancela-se a quitação antes (RN-13, RN-14). */
    static ScheduleException paid() {
        return new ScheduleException(HttpStatus.CONFLICT, "Lançamento quitado",
                "Um lançamento quitado não pode ser alterado. Cancele a quitação antes.", Map.of());
    }

    static ScheduleException canceled() {
        return new ScheduleException(HttpStatus.CONFLICT, "Lançamento cancelado",
                "Um lançamento cancelado não pode ser alterado.", Map.of());
    }

    /** Erros de campo, todos de uma vez. */
    static ScheduleException invalid(Map<String, String> fieldErrors) {
        return new ScheduleException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                fieldErrors);
    }
}
