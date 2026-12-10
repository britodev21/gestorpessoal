package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Dados de um parcelamento novo: o valor total ou o da parcela, exatamente um dos dois (RN-31). */
public record InstallmentPlanCommand(String description, BigDecimal totalAmount, BigDecimal installmentAmount,
                                     int installmentCount, LocalDate firstDueDate, UUID categoryId, UUID accountId) {
}
