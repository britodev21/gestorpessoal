package tech.brunobrito.gestorpessoal.account.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.account.domain.AccountType;
import tech.brunobrito.gestorpessoal.account.domain.FinancialAccount;

/** Conta com o saldo atual. Valores monetários como string decimal (docs/architecture.md §7). */
public record AccountResponse(UUID id, String name, AccountType type, String initialBalance,
                              LocalDate initialBalanceDate, String balance, boolean active) {

    static AccountResponse from(FinancialAccount account, BigDecimal balance) {
        return new AccountResponse(account.getId(), account.getName(), account.getType(),
                money(account.getInitialBalance()), account.getInitialBalanceDate(), money(balance), account.isActive());
    }

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
