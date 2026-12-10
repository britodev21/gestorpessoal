package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * O que o módulo de movimentações precisa do de cartões para as compras (RN-91 a RN-98). Declarada aqui e
 * implementada pelo módulo de cartões, para que movimentações não dependam dele.
 */
public interface CardPurchases {

    /** A compra que acabou de ser gravada: despesa na conta do cartão, pelo total, em {@code installmentCount}x. */
    record PurchaseRecord(UUID transactionId, UUID accountId, BigDecimal amount, LocalDate date, String description,
                          int installmentCount) {
    }

    /** O estorno que acabou de ser gravado: REFUND na conta do cartão, ligado à compra (RN-110). */
    record RefundRecord(UUID refundId, UUID purchaseId, UUID accountId, BigDecimal amount, LocalDate date) {
    }

    /** Em quantas parcelas e em que faturas (meses, em ordem) a compra caiu, e de que cartão. */
    record PurchaseInfo(UUID creditCardId, int installmentCount, List<YearMonth> invoices) {
    }

    /**
     * Distribui a compra nas faturas (RN-93, RN-95) e recalcula os totais e os lançamentos delas (RN-94), na
     * transação de quem chama. Recusa com 400 no campo {@code date} a compra que cairia numa fatura já paga (RN-97).
     */
    PurchaseInfo purchased(UUID userId, PurchaseRecord purchase);

    /**
     * A compra acabou de ser cancelada (e gravada) na transação de quem chama: os itens deixam de contar, o plano de
     * parcelas é cancelado e os totais são recalculados (RN-98). Recusa com 409 se uma fatura ficaria abaixo do que
     * já foi pago nela (RN-97). Não faz nada se a movimentação não é uma compra no cartão.
     */
    void purchaseCanceled(UUID userId, UUID transactionId, String reason);

    /**
     * Põe o estorno, como item negativo, na fatura em que cairia uma compra na data dele, ou na primeira seguinte sem
     * pagamento (RN-112), e recalcula os totais e os lançamentos, na transação de quem chama.
     */
    void refunded(UUID userId, RefundRecord refund);

    /** As compras entre as movimentações pedidas; quem não é compra no cartão fica de fora do mapa. */
    Map<UUID, PurchaseInfo> purchasesOf(Collection<UUID> transactionIds);
}
