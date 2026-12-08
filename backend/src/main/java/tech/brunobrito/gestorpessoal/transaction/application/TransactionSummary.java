package tech.brunobrito.gestorpessoal.transaction.application;

import java.time.LocalDate;
import java.util.UUID;

/** O mínimo de uma movimentação que outro módulo mostra: data, conta e se foi cancelada. */
public record TransactionSummary(UUID id, LocalDate date, UUID accountId, boolean canceled) {
}
