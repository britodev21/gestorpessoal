package tech.brunobrito.gestorpessoal.transaction.domain;

/** Tipo da movimentação: a direção vem do tipo, o valor é sempre positivo (RN-04). */
public enum TransactionType {
    INCOME,
    EXPENSE,
    TRANSFER
}
