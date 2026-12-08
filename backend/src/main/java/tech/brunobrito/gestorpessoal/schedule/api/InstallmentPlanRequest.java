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
import tech.brunobrito.gestorpessoal.schedule.application.InstallmentPlanCommand;

/**
 * Corpo de criação de um parcelamento (docs/architecture.md §10.5). Vem o valor total ou o da parcela,
 * exatamente um (conferido no serviço). A descrição deixa espaço para o " (480/480)" de cada lançamento.
 */
public record InstallmentPlanRequest(
        @NotBlank(message = "Informe a descrição.")
        @Size(max = 240, message = "Use no máximo 240 caracteres.")
        String description,

        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
        BigDecimal totalAmount,

        @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
        BigDecimal installmentAmount,

        @NotNull(message = "Informe o número de parcelas.")
        @Min(value = 1, message = "Use de 1 a 480 parcelas.")
        @Max(value = 480, message = "Use de 1 a 480 parcelas.")
        Integer installmentCount,

        @NotNull(message = "Informe o primeiro vencimento.")
        LocalDate firstDueDate,

        @NotNull(message = "Escolha a categoria.")
        UUID categoryId,

        UUID accountId) {

    public InstallmentPlanRequest {
        description = description == null ? null : description.trim();
    }

    InstallmentPlanCommand toCommand() {
        return new InstallmentPlanCommand(description, totalAmount, installmentAmount, installmentCount, firstDueDate,
                categoryId, accountId);
    }
}
