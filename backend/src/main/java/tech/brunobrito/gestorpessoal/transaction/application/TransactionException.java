package tech.brunobrito.gestorpessoal.transaction.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros de negócio das movimentações (docs/architecture.md §10.3, RN-01, RN-05 a RN-08, RN-62). */
public class TransactionException extends ApiException {

    private TransactionException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    static TransactionException notFound() {
        return new TransactionException(HttpStatus.NOT_FOUND, "Movimentação não encontrada", "A movimentação não existe.",
                Map.of());
    }

    /** Editar uma movimentação cancelada (RN-08, RN-09). */
    static TransactionException canceled() {
        return new TransactionException(HttpStatus.CONFLICT, "Movimentação cancelada",
                "Uma movimentação cancelada não pode ser alterada.", Map.of());
    }

    /** Cancelar de novo: o segundo motivo seria perdido em silêncio (docs/architecture.md §12, item 41). */
    static TransactionException alreadyCanceled() {
        return new TransactionException(HttpStatus.CONFLICT, "Movimentação cancelada",
                "Esta movimentação já foi cancelada.", Map.of());
    }

    /** Segundo saldo inicial na mesma conta (RN-03: no máximo um não cancelado por conta). */
    static TransactionException openingAlreadyExists() {
        return new TransactionException(HttpStatus.CONFLICT, "Saldo inicial já informado",
                "Esta conta já tem saldo inicial. Edite o que existe ou cancele-o antes de informar outro.", Map.of());
    }

    /** A movimentação envolve uma conta arquivada: mudá-la mudaria o saldo da conta (RN-01). */
    static TransactionException archivedAccount() {
        return new TransactionException(HttpStatus.CONFLICT, "Conta arquivada",
                "Reative a conta para alterar as movimentações dela.", Map.of());
    }

    /** Erros de campo do corpo (conta, categoria, forma da transferência, data), todos de uma vez. */
    static TransactionException notRefundable() {
        return new TransactionException(HttpStatus.CONFLICT, "Não é uma compra no cartão",
                "Só compras no cartão de crédito podem ser estornadas.", Map.of());
    }

    static TransactionException fromLoan() {
        return new TransactionException(HttpStatus.CONFLICT, "Recebimento de empréstimo",
                "Este dinheiro veio de um empréstimo. Cancele pelo contrato.", Map.of());
    }

    static TransactionException hasRefunds() {
        return new TransactionException(HttpStatus.CONFLICT, "Compra com estornos",
                "Esta compra tem estornos. Cancele os estornos antes de cancelar a compra.", Map.of());
    }

    static TransactionException invalid(Map<String, String> fieldErrors) {
        return new TransactionException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                fieldErrors);
    }
}
