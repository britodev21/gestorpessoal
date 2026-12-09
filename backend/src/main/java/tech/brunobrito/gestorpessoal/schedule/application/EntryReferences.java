package tech.brunobrito.gestorpessoal.schedule.application;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tech.brunobrito.gestorpessoal.account.application.AccountService;
import tech.brunobrito.gestorpessoal.account.application.AccountSummary;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.category.application.CategorySummary;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;

/**
 * Confere a categoria e a conta prevista de lançamentos, regras e parcelamentos, travando-as como as
 * movimentações. A categoria e a conta que o registro já usa ({@code current}) podem continuar mesmo
 * arquivadas (§12 item 62).
 */
@Component
class EntryReferences {

    private final AccountService accountService;
    private final CategoryService categoryService;

    EntryReferences(AccountService accountService, CategoryService categoryService) {
        this.accountService = accountService;
        this.categoryService = categoryService;
    }

    /** A categoria tem o tipo da direção: a pagar → despesa; a receber → receita (RN-18). */
    void checkCategory(UUID categoryId, EntryDirection direction, UUID current, Map<String, String> errors) {
        Optional<CategorySummary> category = categoryService.findForMovement(categoryId);
        String expected = direction == EntryDirection.OUT ? "EXPENSE" : "INCOME";
        if (category.isEmpty()) {
            errors.put("categoryId", "Categoria não encontrada.");
        } else if (!category.get().active() && !categoryId.equals(current)) {
            errors.put("categoryId", "Esta categoria está arquivada.");
        } else if (!category.get().type().equals(expected)) {
            errors.put("categoryId", direction == EntryDirection.OUT
                    ? "Escolha uma categoria de despesa."
                    : "Escolha uma categoria de receita.");
        }
    }

    /** Conta prevista opcional: nula passa. A conta de um cartão não é conta prevista (§10.6). */
    void checkAccount(UUID accountId, UUID current, Map<String, String> errors) {
        if (accountId == null) {
            return;
        }
        Optional<AccountSummary> account = accountService.lockForMovement(accountId);
        if (account.isEmpty()) {
            errors.put("accountId", "Conta não encontrada.");
        } else if (account.get().creditCard()) {
            errors.put("accountId", "Lançamentos previstos não usam conta de cartão.");
        } else if (!account.get().active() && !accountId.equals(current)) {
            errors.put("accountId", "Esta conta está arquivada.");
        }
    }
}
