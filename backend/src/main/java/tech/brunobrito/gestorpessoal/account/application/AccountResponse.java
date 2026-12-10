package tech.brunobrito.gestorpessoal.account.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.account.domain.AccountType;
import tech.brunobrito.gestorpessoal.account.domain.FinancialAccount;

/**
 * Conta com o saldo atual e o saldo inicial, que é uma movimentação (RN-03). Valores monetários como string
 * decimal (docs/architecture.md §7).
 */
public record AccountResponse(UUID id, String name, AccountType type, String balance, boolean active,
                              OpeningBalanceView openingBalance) {

    /** Saldo inicial como a API devolve: a movimentação, o valor e a data. Nulo quando a conta não tem. */
    public record OpeningBalanceView(UUID transactionId, String amount, LocalDate date) {
    }

    static AccountResponse from(FinancialAccount account, AccountPosition position) {
        OpeningBalance opening = position.opening();
        OpeningBalanceView view = opening == null ? null
                : new OpeningBalanceView(opening.transactionId(), money(opening.amount()), opening.date());
        return new AccountResponse(account.getId(), account.getName(), account.getType(), money(position.balance()),
                account.isActive(), view);
    }

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
