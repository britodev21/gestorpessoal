package tech.brunobrito.gestorpessoal.account.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros de negócio das contas (docs/architecture.md §10.2, RN-01, RN-03, RN-62). */
public class AccountException extends ApiException {

    private static final String DUPLICATE_NAME = "Já existe uma conta com esse nome.";
    private static final String FUTURE_DATE = "A data do saldo não pode estar no futuro.";

    private AccountException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    private static AccountException of(HttpStatus status, String title, String detail) {
        return new AccountException(status, title, detail, Map.of());
    }

    static AccountException notFound() {
        return of(HttpStatus.NOT_FOUND, "Conta não encontrada", "A conta não existe ou foi excluída.");
    }

    static AccountException duplicateName() {
        return new AccountException(HttpStatus.CONFLICT, "Nome já usado", DUPLICATE_NAME, Map.of("name", DUPLICATE_NAME));
    }

    static AccountException nonZeroBalance() {
        return of(HttpStatus.CONFLICT, "Saldo diferente de zero", "Só é possível arquivar uma conta com saldo zero.");
    }

    static AccountException archived() {
        return of(HttpStatus.CONFLICT, "Conta arquivada", "Reative a conta para editá-la.");
    }

    static AccountException inUse() {
        return of(HttpStatus.CONFLICT, "Conta em uso", "Esta conta já tem lançamentos. Arquive-a em vez de excluir.");
    }

    static AccountException futureInitialBalanceDate() {
        return new AccountException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                Map.of("initialBalanceDate", FUTURE_DATE));
    }
}
