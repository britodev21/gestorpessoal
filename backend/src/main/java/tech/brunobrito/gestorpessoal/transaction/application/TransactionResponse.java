package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.transaction.domain.FinancialTransaction;
import tech.brunobrito.gestorpessoal.transaction.domain.PaymentMethod;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionStatus;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/**
 * Movimentação como a API devolve (docs/architecture.md §10.3). Valor em string decimal; conta e
 * categoria só pelo id.
 */
public record TransactionResponse(UUID id, TransactionType type, TransactionStatus status, UUID accountId,
                                  UUID destinationAccountId, UUID categoryId, String amount, LocalDate date,
                                  String description, PaymentMethod paymentMethod, String notes, Instant canceledAt,
                                  String cancelReason) {

    static TransactionResponse from(FinancialTransaction t) {
        return new TransactionResponse(t.getId(), t.getType(), t.getStatus(), t.getAccountId(),
                t.getDestinationAccountId(), t.getCategoryId(), money(t.getAmount()), t.getDate(), t.getDescription(),
                t.getPaymentMethod(), t.getNotes(), t.getCanceledAt(), t.getCancelReason());
    }

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
