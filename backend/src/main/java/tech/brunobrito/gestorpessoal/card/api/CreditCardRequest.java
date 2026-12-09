package tech.brunobrito.gestorpessoal.card.api;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import tech.brunobrito.gestorpessoal.card.application.CreditCardCommand;
import tech.brunobrito.gestorpessoal.card.domain.CardBrand;

/** Corpo de criação e edição do cartão (docs/architecture.md §10.6). O limite chega como string decimal. */
public record CreditCardRequest(
        @NotBlank(message = "Informe o nome.")
        @Size(max = 100, message = "Use no máximo 100 caracteres.")
        String name,
        @NotNull(message = "Escolha a bandeira.")
        CardBrand brand,
        @NotNull(message = "Informe o limite.")
        @DecimalMin(value = "0.00", message = "O limite não pode ser negativo.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos e 2 casas decimais.")
        BigDecimal creditLimit,
        @NotNull(message = "Informe o dia de fechamento.")
        @Min(value = 1, message = "Use um dia de 1 a 31.")
        @Max(value = 31, message = "Use um dia de 1 a 31.")
        Integer closingDay,
        @NotNull(message = "Informe o dia de vencimento.")
        @Min(value = 1, message = "Use um dia de 1 a 31.")
        @Max(value = 31, message = "Use um dia de 1 a 31.")
        Integer dueDay) {

    public CreditCardRequest {
        name = name == null ? null : name.trim();
    }

    CreditCardCommand toCommand() {
        return new CreditCardCommand(name, brand, creditLimit, closingDay, dueDay);
    }
}
