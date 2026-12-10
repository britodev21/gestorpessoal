package tech.brunobrito.gestorpessoal.card.domain;

/**
 * Tipo do item da fatura (docs/architecture.md §10.12): compra (ou parcela) e encargo somam; estorno subtrai; o saldo
 * levado (CARRYOVER) vem em par, −X numa fatura e +X na outra, e não tem movimentação.
 */
public enum InvoiceItemKind {
    PURCHASE,
    REFUND,
    CHARGE,
    CARRYOVER
}
