package tech.brunobrito.gestorpessoal.card.api;

import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Encargo numa fatura (RN-114). */
public record ChargeRequest(@Size(max = 255, message = "Use no máximo 255 caracteres.") String description,
                            BigDecimal amount, UUID categoryId, LocalDate date) {
}
