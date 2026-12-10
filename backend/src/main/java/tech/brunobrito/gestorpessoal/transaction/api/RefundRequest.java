package tech.brunobrito.gestorpessoal.transaction.api;

import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Estorno de compra no cartão (RN-110): a data e a descrição são opcionais. */
public record RefundRequest(BigDecimal amount, LocalDate date,
                            @Size(max = 255, message = "Use no máximo 255 caracteres.") String description) {
}
