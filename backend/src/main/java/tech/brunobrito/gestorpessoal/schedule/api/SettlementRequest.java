package tech.brunobrito.gestorpessoal.schedule.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.application.SettlementCommand;

/** Corpo de "registrar quitação" (docs/architecture.md §10.4, RN-15). Valores chegam como string decimal. */
public record SettlementRequest(
        @NotNull(message = "Escolha a conta.")
        UUID accountId,

        LocalDate date,

        @NotBlank(message = "Informe a descrição.")
        @Size(max = 255, message = "Use no máximo 255 caracteres.")
        String description,

        String paymentMethod,

        @Size(max = 1000, message = "Use no máximo 1000 caracteres.")
        String notes,

        @NotEmpty(message = "Escolha ao menos um lançamento.")
        List<@Valid AllocationRequest> allocations) {

    /** Quanto desta quitação vai para um lançamento: principal, juros e desconto. */
    public record AllocationRequest(
            @NotNull(message = "Escolha o lançamento.")
            UUID scheduledEntryId,

            @NotNull(message = "Informe o valor.")
            @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
            BigDecimal amount,

            @DecimalMin(value = "0.00", message = "Os juros não podem ser negativos.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
            BigDecimal interestAmount,

            @DecimalMin(value = "0.00", message = "O desconto não pode ser negativo.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
            BigDecimal discountAmount) {
    }

    public SettlementRequest {
        description = description == null ? null : description.trim();
        notes = notes == null || notes.isBlank() ? null : notes.trim();
    }

    SettlementCommand toCommand() {
        return new SettlementCommand(accountId, date, description, paymentMethod, notes, allocations.stream()
                .map(a -> new SettlementCommand.Allocation(a.scheduledEntryId(), a.amount(), a.interestAmount(),
                        a.discountAmount()))
                .toList());
    }
}
