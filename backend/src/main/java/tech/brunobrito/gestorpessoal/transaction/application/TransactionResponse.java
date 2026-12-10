package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.transaction.domain.FinancialTransaction;
import tech.brunobrito.gestorpessoal.transaction.domain.PaymentMethod;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionStatus;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/**
 * Movimentação como a API devolve (docs/architecture.md §10.3 e §10.4). Valor em string decimal; conta e
 * categoria só pelo id. {@code allocations} lista o que uma quitação quitou; vazia quando não é quitação. A compra
 * no cartão traz {@code installmentCount}, {@code creditCardId} e os meses das faturas em que caiu ("aaaa-mm");
 * nas outras movimentações eles são nulos e a lista é vazia (docs/architecture.md §10.6).
 */
public record TransactionResponse(UUID id, TransactionType type, TransactionStatus status, UUID accountId,
                                  UUID destinationAccountId, UUID categoryId, String amount, LocalDate date,
                                  String description, PaymentMethod paymentMethod, String notes, Instant canceledAt,
                                  String cancelReason, List<AllocationResponse> allocations,
                                  Integer installmentCount, UUID creditCardId, List<String> invoices,
                                  boolean imported, UUID refundedTransactionId, String refundedAmount) {

    /** Uma alocação da quitação: o lançamento (descrição e categoria) e os valores. */
    public record AllocationResponse(UUID scheduledEntryId, String description, UUID categoryId, String amount,
                                     String interestAmount, String discountAmount) {

        static AllocationResponse from(SettlementAllocation allocation) {
            return new AllocationResponse(allocation.scheduledEntryId(), allocation.entryDescription(),
                    allocation.entryCategoryId(), money(allocation.amount()), money(allocation.interestAmount()),
                    money(allocation.discountAmount()));
        }
    }

    /**
     * {@code purchase} é nulo quando a movimentação não é uma compra no cartão; {@code refunded} é o já estornado da
     * compra (RN-111), nulo fora das compras no cartão.
     */
    static TransactionResponse from(FinancialTransaction t, List<SettlementAllocation> allocations,
                                    CardPurchases.PurchaseInfo purchase, BigDecimal refunded) {
        return new TransactionResponse(t.getId(), t.getType(), t.getStatus(), t.getAccountId(),
                t.getDestinationAccountId(), t.getCategoryId(), money(t.getAmount()), t.getDate(), t.getDescription(),
                t.getPaymentMethod(), t.getNotes(), t.getCanceledAt(), t.getCancelReason(),
                allocations.stream().map(AllocationResponse::from).toList(),
                purchase == null ? null : purchase.installmentCount(),
                purchase == null ? null : purchase.creditCardId(),
                purchase == null ? List.of() : purchase.invoices().stream().map(Object::toString).toList(),
                t.isImported(), t.getRefundedTransactionId(), refunded == null ? null : money(refunded));
    }

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
