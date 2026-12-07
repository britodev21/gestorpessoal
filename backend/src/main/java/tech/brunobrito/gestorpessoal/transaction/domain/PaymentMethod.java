package tech.brunobrito.gestorpessoal.transaction.domain;

/** Meio de pagamento (opcional) de uma movimentação. */
public enum PaymentMethod {
    PIX,
    BOLETO,
    DEBIT_CARD,
    CREDIT_CARD,
    CASH,
    BANK_TRANSFER,
    AUTO_DEBIT,
    OTHER
}
