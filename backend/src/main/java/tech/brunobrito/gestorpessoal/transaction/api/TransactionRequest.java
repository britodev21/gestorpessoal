package tech.brunobrito.gestorpessoal.transaction.api;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionCommand;
import tech.brunobrito.gestorpessoal.transaction.domain.PaymentMethod;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/**
 * Corpo de criação e edição de movimentação (docs/architecture.md §10.3). {@code amount} chega como string
 * decimal. Valor maior que zero e descrição obrigatória valem para todo tipo menos o saldo inicial
 * ({@link MovementShape}).
 */
@MovementShape
public record TransactionRequest(
        @NotNull(message = "Escolha o tipo da movimentação.")
        TransactionType type,

        @NotNull(message = "Escolha a conta.")
        UUID accountId,

        UUID destinationAccountId,

        UUID categoryId,

        @NotNull(message = "Informe o valor.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
        BigDecimal amount,

        LocalDate date,

        @Size(max = 255, message = "Use no máximo 255 caracteres.")
        String description,

        PaymentMethod paymentMethod,

        @Size(max = 1000, message = "Use no máximo 1000 caracteres.")
        String notes,
        @Min(value = 1, message = "Use de 1 a 48 parcelas.")
        @Max(value = 48, message = "Use de 1 a 48 parcelas.")
        Integer installmentCount) {

    public TransactionRequest {
        description = description == null ? null : description.trim();
        notes = notes == null || notes.isBlank() ? null : notes.trim();
    }

    TransactionCommand toCommand() {
        return new TransactionCommand(type, accountId, destinationAccountId, categoryId, amount, date, description,
                paymentMethod, notes, installmentCount);
    }
}
