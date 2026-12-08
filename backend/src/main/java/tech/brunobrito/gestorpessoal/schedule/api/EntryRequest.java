package tech.brunobrito.gestorpessoal.schedule.api;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.application.EntryCommand;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;

/** Corpo de cadastro e edição de lançamento previsto (docs/architecture.md §10.4). {@code amount} chega como string decimal. */
public record EntryRequest(
        @NotNull(message = "Escolha se é a pagar ou a receber.")
        EntryDirection direction,

        @NotBlank(message = "Informe a descrição.")
        @Size(max = 255, message = "Use no máximo 255 caracteres.")
        String description,

        @NotNull(message = "Informe o valor.")
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
        BigDecimal amount,

        @NotNull(message = "Informe o vencimento.")
        LocalDate dueDate,

        LocalDate issueDate,

        @NotNull(message = "Escolha a categoria.")
        UUID categoryId,

        UUID accountId,

        @Size(max = 1000, message = "Use no máximo 1000 caracteres.")
        String notes) {

    public EntryRequest {
        description = description == null ? null : description.trim();
        notes = notes == null || notes.isBlank() ? null : notes.trim();
    }

    EntryCommand toCommand() {
        return new EntryCommand(direction, description, amount, dueDate, issueDate, categoryId, accountId, notes);
    }
}
