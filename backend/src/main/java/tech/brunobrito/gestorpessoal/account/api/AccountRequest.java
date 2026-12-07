package tech.brunobrito.gestorpessoal.account.api;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import tech.brunobrito.gestorpessoal.account.application.AccountCommand;
import tech.brunobrito.gestorpessoal.account.domain.AccountType;

/** Corpo de criação e edição de conta. {@code initialBalance} chega como string decimal. */
public record AccountRequest(
        @NotBlank(message = "Informe o nome.")
        @Size(max = 100, message = "Use no máximo 100 caracteres.")
        String name,

        @NotNull(message = "Escolha o tipo da conta.")
        AccountType type,

        @NotNull(message = "Informe o saldo inicial.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
        BigDecimal initialBalance,

        LocalDate initialBalanceDate) {

    public AccountRequest {
        name = name == null ? null : name.trim();
    }

    AccountCommand toCommand() {
        return new AccountCommand(name, type, initialBalance, initialBalanceDate);
    }
}
