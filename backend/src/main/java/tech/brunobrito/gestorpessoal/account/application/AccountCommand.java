package tech.brunobrito.gestorpessoal.account.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import tech.brunobrito.gestorpessoal.account.domain.AccountType;

/** Dados de criação ou edição de uma conta. {@code initialBalanceDate} nulo significa hoje. */
public record AccountCommand(String name, AccountType type, BigDecimal initialBalance, LocalDate initialBalanceDate) {
}
