package tech.brunobrito.gestorpessoal.transaction.api;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionCommand;
import tech.brunobrito.gestorpessoal.transaction.domain.PaymentMethod;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/** Corpo de criação e edição de movimentação (docs/architecture.md §10.3). {@code amount} chega como string decimal. */
public record TransactionRequest(
        @NotNull(message = "Escolha o tipo da movimentação.")
        TransactionType type,

        @NotNull(message = "Escolha a conta.")
        UUID accountId,

        UUID destinationAccountId,

        UUID categoryId,

        @NotNull(message = "Informe o valor.")
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
        BigDecimal amount,

        LocalDate date,

        @NotBlank(message = "Informe a descrição.")
        @Size(max = 255, message = "Use no máximo 255 caracteres.")
        String description,

        PaymentMethod paymentMethod,

        @Size(max = 1000, message = "Use no máximo 1000 caracteres.")
        String notes) {

    public TransactionRequest {
        description = description == null ? null : description.trim();
        notes = notes == null || notes.isBlank() ? null : notes.trim();
    }

    TransactionCommand toCommand() {
        return new TransactionCommand(type, accountId, destinationAccountId, categoryId, amount, date, description,
                paymentMethod, notes);
    }
}
