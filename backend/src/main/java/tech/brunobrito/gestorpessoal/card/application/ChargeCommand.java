package tech.brunobrito.gestorpessoal.card.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Encargo numa fatura (RN-114): descrição, valor, categoria de despesa e data (padrão: hoje). */
public record ChargeCommand(String description, BigDecimal amount, UUID categoryId, LocalDate date) {
}
