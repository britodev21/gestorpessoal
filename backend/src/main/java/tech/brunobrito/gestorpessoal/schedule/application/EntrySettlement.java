package tech.brunobrito.gestorpessoal.schedule.application;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Uma quitação vista do lançamento previsto: a movimentação, a data, a conta, o que ela quitou dele e a
 * situação (cancelada não conta, RN-16).
 */
public record EntrySettlement(UUID transactionId, LocalDate date, UUID accountId, String amount,
                              String interestAmount, String discountAmount, String status) {
}
