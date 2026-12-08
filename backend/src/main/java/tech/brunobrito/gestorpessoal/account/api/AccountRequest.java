package tech.brunobrito.gestorpessoal.account.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tech.brunobrito.gestorpessoal.account.application.AccountCommand;
import tech.brunobrito.gestorpessoal.account.domain.AccountType;

/** Corpo de criação e edição de conta: nome e tipo. O saldo inicial é uma movimentação à parte (RN-03). */
public record AccountRequest(
        @NotBlank(message = "Informe o nome.")
        @Size(max = 100, message = "Use no máximo 100 caracteres.")
        String name,

        @NotNull(message = "Escolha o tipo da conta.")
        AccountType type) {

    public AccountRequest {
        name = name == null ? null : name.trim();
    }

    AccountCommand toCommand() {
        return new AccountCommand(name, type);
    }
}
