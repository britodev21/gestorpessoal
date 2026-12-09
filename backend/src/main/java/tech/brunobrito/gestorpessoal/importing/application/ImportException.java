package tech.brunobrito.gestorpessoal.importing.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros da importação de extrato (docs/architecture.md §10.9, RN-50 a RN-59). */
public class ImportException extends ApiException {

    private ImportException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    static ImportException notFound() {
        return new ImportException(HttpStatus.NOT_FOUND, "Importação não encontrada", "A importação não existe.",
                Map.of());
    }

    static ImportException rowNotFound() {
        return new ImportException(HttpStatus.NOT_FOUND, "Linha não encontrada", "A linha não existe nesta importação.",
                Map.of());
    }

    static ImportException invalid(Map<String, String> errors) {
        return new ImportException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.", errors);
    }

    /** O mesmo arquivo para a mesma conta enquanto o lote anterior está vivo (RN-53). */
    static ImportException alreadySent() {
        return new ImportException(HttpStatus.CONFLICT, "Arquivo já enviado",
                "Este arquivo já foi enviado para esta conta. Continue a importação anterior ou cancele-a.", Map.of());
    }

    static ImportException closed() {
        return new ImportException(HttpStatus.CONFLICT, "Importação encerrada",
                "Esta importação já foi confirmada ou cancelada.", Map.of());
    }

    static ImportException notMapped() {
        return new ImportException(HttpStatus.CONFLICT, "Colunas não escolhidas",
                "Escolha as colunas do extrato antes de revisar as linhas.", Map.of());
    }

    /** Linhas com erro, já importadas ou repetidas não mudam na revisão. */
    static ImportException rowLocked() {
        return new ImportException(HttpStatus.CONFLICT, "Linha não editável",
                "Linhas com erro, repetidas ou já importadas não mudam.", Map.of());
    }

    static ImportException tooLarge() {
        return new ImportException(HttpStatus.PAYLOAD_TOO_LARGE, "Arquivo grande demais",
                "Envie um arquivo de até 5 MB.", Map.of());
    }
}
