package tech.brunobrito.gestorpessoal.transaction.domain;

/** Movimentações não são apagadas: cancelada sai do saldo e dos totais e fica no histórico (RN-08). */
public enum TransactionStatus {
    POSTED,
    CANCELED
}
