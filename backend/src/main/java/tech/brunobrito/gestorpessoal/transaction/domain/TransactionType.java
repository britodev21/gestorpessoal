package tech.brunobrito.gestorpessoal.transaction.domain;

/**
 * Tipo da movimentação: a direção vem do tipo, e o valor é sempre positivo (RN-04). A exceção é o saldo
 * inicial, que diz quanto a conta tinha no início de um dia e pode ser zero ou negativo (RN-03). O estorno (REFUND)
 * devolve parte de uma compra no cartão: soma ao saldo do cartão e desconta o gasto da categoria (RN-110).
 */
public enum TransactionType {
    INCOME,
    EXPENSE,
    TRANSFER,
    OPENING_BALANCE,
    REFUND,
    /** O dinheiro de um empréstimo que entrou na conta (RN-101): soma ao saldo e não é receita. */
    LOAN_DISBURSEMENT
}
