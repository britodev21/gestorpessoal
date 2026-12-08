package tech.brunobrito.gestorpessoal.schedule.api;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.application.RecurrenceCommand;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceFrequency;

/**
 * Corpo de criação e alteração de uma regra (docs/architecture.md §10.5). {@code intervalCount} ausente é 1.
 * {@code applyToPending} e {@code cancelPendingAfterEnd} só valem na alteração (RN-25, RN-26).
 */
public record RecurrenceRequest(
        @NotNull(message = "Escolha se é a pagar ou a receber.")
        EntryDirection direction,

        @NotBlank(message = "Informe a descrição.")
        @Size(max = 255, message = "Use no máximo 255 caracteres.")
        String description,

        @NotNull(message = "Informe o valor.")
        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
        BigDecimal amount,

        @NotNull(message = "Escolha a categoria.")
        UUID categoryId,

        UUID accountId,

        @NotNull(message = "Escolha a frequência.")
        RecurrenceFrequency frequency,

        @Min(value = 1, message = "Use um intervalo de 1 a 99.")
        @Max(value = 99, message = "Use um intervalo de 1 a 99.")
        Integer intervalCount,

        @NotNull(message = "Informe o início.")
        LocalDate startDate,

        LocalDate endDate,

        Boolean applyToPending,

        Boolean cancelPendingAfterEnd) {

    public RecurrenceRequest {
        description = description == null ? null : description.trim();
        intervalCount = intervalCount == null ? 1 : intervalCount;
    }

    RecurrenceCommand toCommand() {
        return new RecurrenceCommand(direction, description, amount, categoryId, accountId, frequency, intervalCount,
                startDate, endDate);
    }
}
