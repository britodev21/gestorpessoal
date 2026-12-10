package tech.brunobrito.gestorpessoal.transaction.application;

import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/**
 * Filtros da lista de movimentações; todos opcionais. {@code from} e {@code to} são inclusivos;
 * {@code accountId} casa com a conta de origem ou de destino.
 */
public record TransactionFilter(LocalDate from, LocalDate to, UUID accountId, UUID categoryId, TransactionType type,
                                boolean includeCanceled) {
}
