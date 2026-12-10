package tech.brunobrito.gestorpessoal.card.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Situação da fatura, calculada e nunca gravada (RN-99, §12 item 81). */
public enum InvoiceStatus {
    OPEN,
    CLOSED,
    PARTIALLY_PAID,
    PAID,
    OVERDUE;

    /**
     * Aberta até o fechamento; depois, paga sem restante, atrasada se venceu com restante, parcial com algo
     * pago, senão fechada.
     */
    public static InvoiceStatus of(LocalDate today, LocalDate closingDate, LocalDate dueDate, BigDecimal remaining,
                                   BigDecimal paid) {
        if (today.isBefore(closingDate)) {
            return OPEN;
        }
        if (remaining.signum() == 0) {
            return PAID;
        }
        if (today.isAfter(dueDate)) {
            return OVERDUE;
        }
        return paid.signum() > 0 ? PARTIALLY_PAID : CLOSED;
    }
}
